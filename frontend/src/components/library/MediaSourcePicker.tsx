import { FolderOpen, Paperclip, Upload } from "lucide-react";
import { useEffect, useRef, useState } from "react";

type MediaSourcePickerProps = {
  disabled: boolean;
  label?: string;
  onUpload?: () => void;
  onChooseFromLibrary: () => void;
};

export function MediaSourcePicker({
  disabled,
  label,
  onUpload,
  onChooseFromLibrary,
}: MediaSourcePickerProps) {
  const pickerRef = useRef<HTMLDivElement>(null);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const [open, setOpen] = useState(false);

  useEffect(() => {
    if (!open) return;

    function handlePointerDown(event: PointerEvent) {
      if (!pickerRef.current?.contains(event.target as Node)) setOpen(false);
    }

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        setOpen(false);
        triggerRef.current?.focus();
      }
    }

    document.addEventListener("pointerdown", handlePointerDown);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("pointerdown", handlePointerDown);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [open]);

  function choose(action: () => void) {
    setOpen(false);
    action();
  }

  return (
    <div className="media-source-picker" ref={pickerRef}>
      <button
        ref={triggerRef}
        type="button"
        className={`media-source-trigger${label ? " media-source-trigger-labeled" : ""}`}
        aria-label={label ?? "Choose file source"}
        aria-haspopup="menu"
        aria-expanded={open}
        title={label ?? "Choose file source"}
        disabled={disabled}
        onClick={() => setOpen((current) => !current)}
      >
        <Paperclip size={16} aria-hidden="true" />
        {label && <span>{label}</span>}
      </button>
      {open && (
        <div className="media-source-menu" role="menu">
          {onUpload && (
            <button type="button" role="menuitem" onClick={() => choose(onUpload)}>
              <Upload size={16} aria-hidden="true" />
              Upload from this Device
            </button>
          )}
          <button
            type="button"
            role="menuitem"
            onClick={() => choose(onChooseFromLibrary)}
          >
            <FolderOpen size={16} aria-hidden="true" />
            Browse the Library
          </button>
        </div>
      )}
    </div>
  );
}
