import type { MediaItem } from "../../types";
import { MediaTile, mediaLineageLabel } from "../media/MediaTile";
import { formatDate } from "../../format";

type LibraryMediaGridProps = {
  items: MediaItem[];
  onOpen: (item: MediaItem) => void;
  onDownload: (item: MediaItem) => void;
  onDelete: (item: MediaItem) => void;
  onEdit: (item: MediaItem) => void;
};

/** Stored files shown as plain tiles, without the generation they came from. */
export function LibraryMediaGrid({
  items,
  onOpen,
  onDownload,
  onDelete,
  onEdit,
}: LibraryMediaGridProps) {
  return (
    <div className="library-grid">
      {items.map((item) => (
        <article className="library-card" key={item.id}>
          <MediaTile
            item={item}
            alt={item.name}
            className="library-media-tile"
            lineageLabel={mediaLineageLabel(item)}
            onOpen={() => onOpen(item)}
            onDownload={() => onDownload(item)}
            onEdit={() => onEdit(item)}
            onDelete={() => onDelete(item)}
          />
          <div className="library-card-caption">
            <h3 className="library-name" title={item.name}>{item.name}</h3>
            <div className="library-metadata">
              <div className="library-metadata-row">
                <span className="library-metadata-label">
                  {formatDate(item.createdAt)}
                </span>
                <span className="library-metadata-label">
                  {item.mediaType === "video" ? "Video" : "Image"}
                </span>
                {item.width && item.height && (
                  <span className="library-metadata-label">
                    {item.width}×{item.height}
                  </span>
                )}
              </div>
            </div>
          </div>
        </article>
      ))}
    </div>
  );
}
