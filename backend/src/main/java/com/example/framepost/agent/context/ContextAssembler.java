package com.example.framepost.agent.context;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import com.example.framepost.agent.AgentRun;
import com.example.framepost.page.PageDeletedEvent;

/** Builds the agent's developer message: runs the providers, applies budgets and escapes stored text. */
@Service
public class ContextAssembler {

    public record Assembled(String text, ContextSnapshot snapshot) {
    }

    private record Draft(ContextBlock block, List<ContextBlock.Field> fields) {
    }

    private final List<ContextProvider> providers;
    private final ApplicationContextProvider application;
    private final MongoTemplate mongo;
    private final Set<String> disabled;

    public ContextAssembler(List<ContextProvider> providers, ApplicationContextProvider application,
            MongoTemplate mongo, @Value("${framepost.agent.context.disabled-layers:}") String disabled) {
        this.providers = providers.stream().sorted(Comparator.comparingInt(ContextProvider::order)).toList();
        this.application = application;
        this.mongo = mongo;
        this.disabled = java.util.Arrays.stream(disabled.split(",")).map(String::trim)
                .filter(layer -> !layer.isEmpty()).collect(Collectors.toSet());
    }

    public Assembled assemble(ContextRequest request) {
        List<Draft> drafts = providers.stream()
                .filter(provider -> provider.layer() == null || !disabled.contains(provider.layer()))
                .flatMap(provider -> provider.provide(request).stream())
                .map(block -> new Draft(block, new ArrayList<>(block.fields())))
                .toList();
        List<String> dropped = trim(drafts);

        StringBuilder text = new StringBuilder();
        List<ContextSnapshot.Block> blocks = new ArrayList<>();
        for (Draft draft : drafts) {
            String rendered = render(draft);
            text.append(rendered).append('\n');
            blocks.add(new ContextSnapshot.Block(draft.block().name(), draft.block().level(), tokens(rendered),
                    draft.block().versions()));
        }
        AgentRun run = request.run();
        List<String> allDropped = new ArrayList<>(dropped);
        if (run.historyTokens > 0) {
            blocks.add(new ContextSnapshot.Block("history", ContextLevel.APPLICATION, run.historyTokens, Map.of()));
            allDropped.addAll(run.historyDropped);
        }
        String runId = run.id;
        String version = application.version();
        // The same context has the same id, so later steps of a run reuse the stored snapshot.
        String id = UUID.nameUUIDFromBytes((runId + version + blocks + allDropped)
                .getBytes(StandardCharsets.UTF_8)).toString();
        return new Assembled(text.toString(), new ContextSnapshot(id, request.run().userId, request.run().pageId,
                runId, version, blocks, allDropped, Instant.now()));
    }

    public void save(ContextSnapshot snapshot) {
        mongo.save(snapshot);
    }

    public ContextSnapshot find(String id, String userId) {
        return id == null ? null : mongo.findOne(new Query(Criteria.where("_id").is(id).and("userId").is(userId)),
                ContextSnapshot.class);
    }

    @EventListener
    public void onPageDeleted(PageDeletedEvent event) {
        mongo.remove(new Query(Criteria.where("pageId").is(event.pageId()).and("userId").is(event.userId())),
                ContextSnapshot.class);
    }

    /** Drops unlocked fields, latest first, until every tier fits its budget. */
    private static List<String> trim(List<Draft> drafts) {
        List<String> dropped = new ArrayList<>();
        for (ContextBlock.Tier tier : ContextBlock.Tier.values()) {
            List<Draft> members = drafts.stream().filter(draft -> draft.block().tier() == tier).toList();
            while (members.stream().mapToInt(draft -> tokens(render(draft))).sum() > tier.tokens) {
                if (!dropOne(members, dropped)) {
                    break;
                }
            }
        }
        return dropped;
    }

    private static boolean dropOne(List<Draft> members, List<String> dropped) {
        for (int block = members.size() - 1; block >= 0; block--) {
            Draft draft = members.get(block);
            for (int field = draft.fields().size() - 1; field >= 0; field--) {
                if (!draft.fields().get(field).locked()) {
                    dropped.add(draft.block().name() + ":" + draft.fields().remove(field).label());
                    return true;
                }
            }
        }
        return false;
    }

    private static String render(Draft draft) {
        ContextBlock block = draft.block();
        StringBuilder text = new StringBuilder(block.intro());
        if (block.tag() != null) {
            text.append('<').append(block.tag()).append(">\n");
            draft.fields().forEach(field -> text.append(field.label()).append(": ")
                    .append(escape(field.value())).append('\n'));
            text.append("</").append(block.tag()).append(">\n");
        }
        return text.append(block.outro()).toString();
    }

    static String escape(String value) {
        return value == null ? "" : value.replace("&", "&amp;").replace("\"", "&quot;")
                .replace("<", "&lt;").replace(">", "&gt;");
    }

    static int tokens(String text) {
        return (text.length() + 3) / 4;
    }
}
