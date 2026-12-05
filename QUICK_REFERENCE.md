# Developer Quick Reference - Framepost Agent System

## Project Structure

```
frame-post-phase-1/
├── backend/                          # Spring Boot Java backend
│   ├── src/main/java/
│   │   └── com/example/framepost/
│   │       └── chat/
│   │           ├── ChatService.java                 # Main orchestrator
│   │           ├── ChatConfiguration.java           # Spring bean config
│   │           ├── InstructionToolHandler.java      # Tool implementation
│   │           └── agent/
│   │               ├── AgentLoopClient.java         # Core loop logic
│   │               ├── AgentEvent.java              # Event model
│   │               ├── AgentEventRepository.java    # MongoDB persistence
│   │               └── AgentLoopCallbacks.java      # Event interface
│   └── src/test/java/                               # 110 tests
│
├── frontend/                         # React/TypeScript frontend
│   ├── src/
│   │   ├── chatApi.ts               # SSE parsing and API client
│   │   ├── chatApi.test.ts          # 10 tests
│   │   ├── styles.css               # UI styling
│   │   └── components/
│   │       └── ChatPanel.tsx        # Main chat UI component
│   └── package.json                 # Dependencies
│
├── AGENT_CONVERSION_SUMMARY.md       # Architecture & design
├── USING_THE_AGENT.md              # User guide
└── QUICK_REFERENCE.md              # This file
```

## Backend Architecture

### Key Classes

#### ChatService.java
Main orchestrator for chat operations.

**Key Methods**:
```java
void streamMessage(String conversationId, String content, ChatModel model, 
                   AsyncContext asyncContext)
  - Streams assistant response with agent loop
  
private void executeAgentLoop(ChatConversation conversation, String content, ...)
  - Core agent execution with AgentLoopClient
  
void send(SseEmitter emitter, String event, Object data)
  - Sends SSE events to frontend
```

**Key Fields**:
- `agentLoop`: AgentLoopClient for running agent
- `agentEvents`: AgentEventRepository for persistence
- `instructionToolHandler`: Tool execution handler
- `agentResponseService`: Response processing

#### AgentLoopClient.java
Core agent execution loop with OpenAI integration.

**Key Method**:
```java
void runAgent(String systemPrompt, String userPrompt, 
              AgentLoopCallbacks callbacks)
  - Runs agent loop with tool continuation
  - Streams all events via callbacks
  - Uses virtual threads for non-blocking execution
```

**Features**:
- OpenAI API streaming integration
- Tool invocation and continuation
- Multi-turn reasoning loop
- Proper error handling

#### InstructionToolHandler.java
Handles read/update/create operations for instruction files.

**Key Methods**:
```java
Map<String, ToolHandler> buildToolHandlers()
  - Returns map of all available tools
  
ToolCallResult handleInstructionTool(ToolCall call)
  - Routes tool calls to appropriate handler
  - Collects and returns proposals
```

**Tool Implementations**:
- `read_instruction_file`: Read file by ID
- `update_instruction_file`: Create update proposal
- `create_instruction_file`: Create new file proposal

#### AgentEventRepository.java
MongoDB repository for agent execution events.

**Key Methods**:
```java
AgentEvent save(AgentEvent event)
  - Persist event to MongoDB
  
List<AgentEvent> findByConversationId(String conversationId)
  - Query events for a conversation
```

### Event Flow

```
User Message
    ↓
ChatService.streamMessage()
    ↓
executeAgentLoop() creates AgentResponseCallbacks
    ↓
AgentLoopClient.runAgent()
    ├─→ onThinking() → emit("thinking", {text})
    ├─→ onContentDelta() → emit("delta", {text})
    ├─→ onToolCall() → emit("tool_call", {...})
    ├─→ onToolResult() → emit("tool_result", {...})
    └─→ onError() → emit("error", {message})
    ↓
Each callback:
    ├─→ Saves AgentEvent to MongoDB
    └─→ Sends SSE event to frontend
```

## Frontend Architecture

### Key Files

#### chatApi.ts
API client and SSE parsing.

**ChatStreamEvent Type**:
```typescript
type ChatStreamEvent = 
  | { type: "delta"; text: string }
  | { type: "thinking"; text: string }
  | { type: "tool_call"; call_id: string; tool_name: string; arguments: string }
  | { type: "tool_result"; call_id: string; result: string }
  | { type: "instruction_proposal"; proposal: InstructionFileProposal }
  | { type: "complete" }
  | { type: "error"; message: string };
```

**Key Functions**:
```typescript
async streamMessage(conversationId, content, model, onEvent, ...)
  - Streams message and calls onEvent for each SSE event
  
function parseSseFrame(frame: string): ChatStreamEvent | null
  - Parses SSE frames into typed events
```

#### ChatPanel.tsx
Main chat UI component.

**Agent State**:
```typescript
const [thinkingText, setThinkingText] = useState("");      // Accumulates thinking
const [showThinking, setShowThinking] = useState(false);   // Toggle visibility
const [toolCalls, setToolCalls] = useState<Map<...>>();   // Map: id → {tool, args, result}
```

**Event Handler**:
```typescript
function handleStreamEvent(streamEvent: ChatStreamEvent) {
  if (streamEvent.type === "thinking") {
    setThinkingText(current => current + streamEvent.text);
    setShowThinking(true);
  } else if (streamEvent.type === "tool_call") {
    setToolCalls(current => {
      const updated = new Map(current);
      updated.set(streamEvent.call_id, {
        tool: streamEvent.tool_name,
        args: streamEvent.arguments
      });
      return updated;
    });
  } else if (streamEvent.type === "tool_result") {
    // Update result in existing tool call
  }
  // ... other event types
}
```

**UI Components**:
- `<details className="thinking-block">` - Collapsible thinking
- `<div className="tools-block">` - Tool execution display
- `<article className="chat-message assistant streaming">` - Response content

#### styles.css
Styling for agent events.

**Key Classes**:
- `.thinking-block` - Thinking container
- `.tools-block` - Tools container
- `.tool-call` - Individual tool
- `.tool-name` - Tool name styling
- `.tool-args` - Arguments display
- `.tool-result` - Result display

### SSE Event Format

Backend sends events in Server-Sent Events format:

```
event: thinking
data: {"text":"Let me think..."}

event: tool_call
data: {"call_id":"tc1","tool_name":"read_instruction_file","arguments":"{\"fileId\":\"tone\"}"}

event: tool_result
data: {"call_id":"tc1","result":"Current tone guide..."}

event: delta
data: {"text":"Based on the "}

event: delta
data: {"text":"tone guide, "}

event: complete
data: {}
```

## Development Workflow

### Adding a New Tool

1. **Define Tool** in ToolRegistry:
```java
new ToolDefinition("my_tool", "Description", new Parameters(...))
```

2. **Implement Handler** in InstructionToolHandler:
```java
private ToolCallResult handleMyTool(ToolCall call) {
    // Validate inputs
    // Execute operation
    // Return ToolCallResult
}
```

3. **Register Tool** in buildToolHandlers():
```java
handlers.put("my_tool", call -> handleMyTool(call));
```

### Adding Frontend Event Type

1. **Extend ChatStreamEvent** in chatApi.ts:
```typescript
| { type: "my_event"; data: MyData }
```

2. **Add Parser** in parseSseFrame():
```typescript
if (eventType === "my_event" && ...) {
  return { type: "my_event", data: ... };
}
```

3. **Handle in ChatPanel** in handleStreamEvent():
```typescript
} else if (streamEvent.type === "my_event") {
  // Update state
}
```

4. **Add UI Component**:
```typescript
{myData && (
  <article className="chat-message assistant my-event">
    {/* Display content */}
  </article>
)}
```

## Testing

### Backend Tests
Run all tests:
```bash
mvn clean test
```

Run specific test class:
```bash
mvn test -Dtest=ChatServiceTest
```

Run with coverage:
```bash
mvn clean test jacoco:report
```

**Test Classes**:
- `ChatServiceTest` (110 tests total)
- `InstructionToolHandlerTest` (5 tests)
- `AgentLoopClientTest` (pre-existing)

### Frontend Tests
Run all tests:
```bash
npm run test
```

Watch mode:
```bash
npm run test -- --watch
```

Coverage:
```bash
npm run test -- --coverage
```

**Test Files**:
- `src/chatApi.test.ts` (10 tests)

## Debugging

### View Agent Execution Events

**Browser DevTools**:
1. Open Network tab
2. Find `/api/chats/.../messages/stream` request
3. Look for Response stream preview
4. Each SSE event visible

**Backend Logs**:
- Agent loop execution logged
- Tool execution logged
- Event persistence logged

### Query Agent Events (Backend)

```java
// Get all events for a conversation
List<AgentEvent> events = agentEventRepository
    .findByConversationId(conversationId);

// Find by event type
events.stream()
    .filter(e -> e.eventType().equals("tool_call"))
    .forEach(System.out::println);
```

### Inspect MongoDB Events

```bash
# Connect to MongoDB
mongosh

# Switch to database
use framepost

# Find agent events
db.agent_events.find({ "conversationId": "..." })

# Count by type
db.agent_events.aggregate([
  { $group: { _id: "$eventType", count: { $sum: 1 } } }
])
```

## Performance Optimization

### Frontend
- Thinking block collapsed by default to avoid DOM bloat
- Tool calls stored in Map for O(1) result updates
- CSS transitions use `transform` and `opacity` for 60fps

### Backend
- Virtual threads prevent blocking on I/O
- AgentLoopClient uses streaming for memory efficiency
- Compound index on (conversationId, timestamp) for queries

### Scaling Considerations
- Implement rate limiting on SSE endpoints
- Add timeout handling for long-running agents
- Batch events for high-frequency scenarios
- Consider caching for frequently accessed instruction files

## Troubleshooting

| Issue | Solution |
|-------|----------|
| Agent not responding | Check OpenAI API key in environment |
| Tool execution fails | Verify file IDs in instruction files |
| SSE connection drops | Browser automatically reconnects; check network |
| Thinking not visible | Click "Show thinking..." to expand |
| Proposals not appearing | Check InstructionToolHandler event emission |
| Tests failing | Run `mvn clean test` to reset state |

## Useful Commands

```bash
# Backend build
mvn clean package

# Backend test
mvn clean test

# Frontend build
npm run build

# Frontend test
npm run test

# Start development
npm run dev          # Frontend (port 5173)
mvn spring-boot:run  # Backend (port 8080)

# TypeScript check
npx tsc --noEmit

# View git history
git log --oneline -20
```

## Documentation Files

- `AGENT_CONVERSION_SUMMARY.md` - Comprehensive architecture overview
- `USING_THE_AGENT.md` - User guide for chat features
- `QUICK_REFERENCE.md` - This file (developer reference)

## Code Style

- **Java**: Spring Boot conventions, records for data classes
- **TypeScript**: Functional components with hooks, no classes
- **CSS**: CSS Grid/Flexbox, mobile-first responsive design
- **Testing**: Jest/Vitest for unit tests, MockMvc for integration

## Contributing

1. Create feature branch: `git checkout -b feature/my-feature`
2. Make changes with tests
3. Run full test suite: `mvn clean test` + `npm run test`
4. Commit with descriptive message
5. Push and create pull request

## Resources

- OpenAI API Docs: https://platform.openai.com/docs
- Spring Boot: https://spring.io/projects/spring-boot
- React Docs: https://react.dev
- MongoDB: https://www.mongodb.com/docs
