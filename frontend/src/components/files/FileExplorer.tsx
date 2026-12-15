import { ChevronDown, ChevronRight, FileText } from "lucide-react";
import { useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { isDirty, type FilesWorkspaceState } from "./useFilesWorkspace";

type FileExplorerProps = {
  workspace: FilesWorkspaceState;
  filesPath: string;
};

export function FileExplorer({ workspace, filesPath }: FileExplorerProps) {
  const { files, groups, tabs, activeTab, openFile } = workspace;
  const navigate = useNavigate();
  const location = useLocation();
  const onFilesPage = location.pathname === filesPath;
  const [globalOpen, setGlobalOpen] = useState(false);

  return (
    <div className="files-explorer" role="group" aria-label="Instruction files">
      {files === null ? (
        <p className="files-explorer-status">Loading files...</p>
      ) : (
        groups.map((group) => {
          const collapsible = group.label === "Global" && groups.length > 1;
          const isOpen = !collapsible || globalOpen;
          return (
          <div className="files-explorer-group" key={group.label}>
            {collapsible ? (
              <button
                type="button"
                className="files-explorer-group-label files-explorer-group-toggle"
                aria-expanded={isOpen}
                onClick={() => setGlobalOpen((open) => !open)}
              >
                {isOpen ? (
                  <ChevronDown size={12} aria-hidden="true" />
                ) : (
                  <ChevronRight size={12} aria-hidden="true" />
                )}
                {group.label} ({group.items.length})
              </button>
            ) : (
              <span className="files-explorer-group-label">{group.label}</span>
            )}
            {isOpen && group.items.length === 0 && (
              <span className="files-explorer-status">No files</span>
            )}
            {isOpen && group.items.map((file) => {
              const openTab = tabs.find((tab) => tab.fileId === file.id);
              return (
                <div
                  key={file.id}
                  className={
                    onFilesPage && activeTab?.fileId === file.id
                      ? "files-explorer-item active"
                      : "files-explorer-item"
                  }
                >
                  <button
                    type="button"
                    className="files-explorer-open"
                    title={file.name}
                    onClick={() => {
                      openFile(file);
                      navigate(filesPath);
                    }}
                  >
                    <FileText size={14} strokeWidth={2} aria-hidden="true" />
                    <span>{file.name}</span>
                    {openTab && isDirty(openTab) && (
                      <span className="files-dirty-dot" aria-label="Unsaved" />
                    )}
                  </button>
                </div>
              );
            })}
          </div>
          );
        })
      )}
    </div>
  );
}
