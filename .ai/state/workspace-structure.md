# Workspace Structure Standard

## Workspace Hierarchy

The persistent workspace lives at `/workspace` in the app-scoped files storage:

```
/workspace
  /projects       # User projects and active code bases
  /apps           # Deployed dynamic micro-applications
  /websites       # Dynamic web projects and local sites
  /agents         # Agent profiles, prompts, and memory scopes
  /tools          # Custom tool schemas and executable specifications
  /automations    # Scheduled triggers and event rules
  /models         # Model definitions, local cache, and configs
  /memory         # Long-term knowledge base and vector/semantic cache
  /configs        # Host configuration, provider endpoints, and preferences
  /logs           # Audit logs, operation journals, and event traces
  /snapshots      # Workspace snapshots for undo and restore
```

## Node Representation
Every element is modeled as a `WorkspaceNode`:
- `WorkspaceDirectory`: Contains child nodes, path, metadata.
- `WorkspaceFile`: Contains content, mimeType, checksum, size, and version.
