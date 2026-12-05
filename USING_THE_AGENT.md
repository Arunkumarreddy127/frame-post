# Using the Framepost Agent

This guide explains how to interact with the Framepost Chat agent and understand its reasoning process.

## Overview

The Framepost Chat has been upgraded to an agentic system similar to GitHub Copilot CLI. When you send a message, the agent can:

1. **Think** through problems with internal reasoning traces
2. **Use tools** to read and modify instruction files
3. **Stream responses** in real-time with visible thinking and tool execution

## User Interface

### Message Composition

The chat composer works like before:
- Type your message
- Optionally attach files or select instruction files
- Press Enter or click the send button
- The agent processes your request and streams the response

### Real-Time Agent Execution

As the agent processes your request, you'll see:

#### 1. Thinking Block (Optional)
- Shows the agent's internal reasoning
- Appears as a collapsed `Show thinking...` section
- Click to expand and read the agent's thought process
- Useful for understanding why the agent made certain decisions

```
thinking
├── Show thinking...
└── [Expanded view]
    └── The agent analyzed your request and determined...
        Since the user asked for..., I should...
```

#### 2. Tool Calls
- Shows each tool the agent uses
- Displays tool name (read_instruction_file, update_instruction_file, etc.)
- Expandable sections show:
  - **Arguments**: Parameters passed to the tool (JSON formatted)
  - **Result**: Tool execution result (when completed)
- Status indicator (✓ completed) appears when tool finishes

```
tools
├── Tool: read_instruction_file
│   ├── Arguments ▼
│   │   └── {"fileId": "tone-guide"}
│   └── Result ▼
│       └── Current content of tone guide file...
└── Tool: update_instruction_file
    ├── Arguments ▼
    │   └── {"fileId": "tone-guide", "proposedContent": "..."}
    └── Result ▼
        └── Proposal created and awaiting approval...
```

#### 3. Assistant Response
- Real-time content streaming with deltas
- Appears below thinking and tool blocks
- Complete response shown as it arrives
- Fully formatted markdown with links, code blocks, etc.

### Tool Result Handling

#### Read Tool Results
When the agent reads a file:
1. Tool execution begins immediately
2. File content appears in the Result section
3. Agent continues processing based on the content

#### Update Tool Results
When the agent proposes file changes:
1. Proposal appears as a separate UI block
2. You review the proposed changes
3. Click "Accept" or "Reject" to approve/deny
4. Agent continues based on your decision

#### Create Tool Results
When the agent creates new files:
1. Proposal shows file name and initial content
2. You can preview the content
3. Approve to save the file
4. File becomes available for future use

## Common Workflows

### Workflow 1: Ask the Agent to Analyze an Instruction File

```
You: "What's the current tone guide for our responses?"

Agent Actions:
1. Thinks: "User wants to review the tone guide"
2. Uses: read_instruction_file(fileId: "tone-guide")
3. Result: Shows file content in tool result section
4. Responds: "The current tone guide specifies..."
```

### Workflow 2: Ask the Agent to Update Instructions

```
You: "Update the tone guide to be more professional"

Agent Actions:
1. Thinks: "User wants to make tone more professional"
2. Uses: read_instruction_file to get current content
3. Thinks: "I should modify to add professional guidelines"
4. Uses: update_instruction_file with new content
5. Proposal: Shows proposed changes in UI
6. Responds: "I've proposed updates to the tone guide..."
```

You can then:
- Review the proposed changes
- Click "Accept" to approve
- Or request modifications

### Workflow 3: Create New Guidelines

```
You: "Create a new instruction file for API response formatting"

Agent Actions:
1. Thinks: "User wants new guidelines for API responses"
2. Uses: create_instruction_file(name: "API Format", content: "...")
3. Proposal: Shows new file content
4. Responds: "I've created a new instruction file..."
```

## Understanding Agent Thinking

The thinking block shows the agent's reasoning process:

```
Let me analyze this request. The user is asking me to review 
and update the tone guidelines. I should:
1. First read the current content to understand what exists
2. Identify areas that need improvement
3. Create a comprehensive update proposal
4. Present the changes clearly
```

This helps you understand:
- **Why** the agent chose certain tools
- **What** the agent understood from your request
- **How** the agent is reasoning through the problem

## Interrupting Agent Execution

If you want to stop the agent:
- Look for the "Stop" button that appears while the agent is running
- Click it to stop the current execution
- The streaming will halt and you can read the partial response

## Error Handling

If the agent encounters an error:

**Tool Execution Error**
- Red "✗ failed" indicator on the tool
- Error message shown in result section
- Agent continues with alternative approach if possible

**General Error**
- Error message appears below the composer
- Retry button available
- Previous messages remain for context

## Tips for Best Results

1. **Be Specific**: Clear, detailed requests help the agent choose the right tools
2. **Review Thinking**: Expand the thinking block to verify the agent understood correctly
3. **Check Tool Results**: Ensure each tool executed as expected
4. **Review Proposals**: Always review file changes before approving
5. **Provide Feedback**: Reject proposals to guide the agent toward better results

## Technical Details

### Event Types (Advanced)

The agent emits different event types (visible in developer console):

- `thinking`: Agent reasoning traces
- `tool_call`: Tool invocation with arguments
- `tool_result`: Tool execution result
- `delta`: Response content streaming
- `instruction_proposal`: File change proposal
- `error`: Execution errors
- `complete`: Response finished

### Performance

- **Streaming**: Events arrive immediately as they happen
- **Non-blocking**: UI remains responsive during agent execution
- **State Management**: Frontend properly manages thinking and tool state

## FAQ

**Q: Why is thinking collapsed by default?**
A: To keep the UI clean. Expand it only when you want to understand the reasoning.

**Q: Can I see all previous agent events?**
A: Yes! All events are persisted in the backend. You can query agent execution history via the API.

**Q: What if I disagree with a proposal?**
A: Reject it and explain why. The agent will adapt and propose new changes.

**Q: Can the agent modify files without approval?**
A: No. All file modifications require your explicit approval through proposals.

**Q: What tools does the agent have access to?**
A: Currently: read_instruction_file, update_instruction_file, create_instruction_file. More tools can be added.

## Next Steps

For developers: See `AGENT_CONVERSION_SUMMARY.md` for technical implementation details.
