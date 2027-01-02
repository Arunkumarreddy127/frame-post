package com.example.framepost.format;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Dropdown options from {@code style-options.json}. Adding an option needs no code. */
@Component
public class StyleOptions {

    public record Option(String id, String name, String prompt, String preview) {
    }

    public record Catalog(int version, List<Option> artStyle, List<Option> movement, List<Option> mood,
            List<Option> frame) {
    }

    private final Catalog catalog;

    public StyleOptions() {
        try (var input = new ClassPathResource("style-options.json").getInputStream()) {
            catalog = new ObjectMapper().readValue(input, Catalog.class);
        } catch (IOException exception) {
            throw new UncheckedIOException("Unable to read style-options.json", exception);
        }
    }

    public Catalog catalog() {
        return catalog;
    }

    /** The card text for one dimension, or null when it is left on Auto. */
    public String look(StyleChoices choices) {
        return text(catalog.artStyle(), choices.artStyle());
    }

    public String motion(StyleChoices choices) {
        List<String> texts = new ArrayList<>();
        choices.movements().forEach(movement -> texts.add(text(catalog.movement(), movement)));
        if (texts.isEmpty()) {
            return null;
        }
        String main = texts.getFirst();
        return texts.size() == 1 ? main : main + ". Also: " + String.join("; ", texts.subList(1, texts.size()));
    }

    public String tone(StyleChoices choices) {
        return text(catalog.mood(), choices.mood());
    }

    public String aspectRatio(StyleChoices choices) {
        return text(catalog.frame(), choices.frame());
    }

    /** A value that is not an option id is the user's custom text. */
    private static String text(List<Option> options, String value) {
        if (value == null) {
            return null;
        }
        return options.stream().filter(option -> option.id().equals(value))
                .map(Option::prompt).findFirst().orElse(value);
    }
}
