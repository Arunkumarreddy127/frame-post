import { useEffect, useState, type ReactNode } from "react";
import { ChevronRight, Clapperboard, Image, Maximize2 } from "lucide-react";
import { Link, useParams } from "react-router-dom";
import { AppShell } from "../components/AppShell";
import type { ShellRouteProps, CatalogGenerationType } from "../types";
import { getCatalog } from "../generationApi";

type CreatePageProps = ShellRouteProps & {
  pageId?: string;
};

type TypeItem = CatalogGenerationType & {
  to: string;
  icon: ReactNode;
};

const TYPE_DESCRIPTIONS: Record<string, string> = {
  image: "Turn a text description into images, optionally guided by reference images.",
  video: "Animate a prompt or an image into a short video clip.",
  upscale: "Increase the resolution of an existing image or video.",
};

function getIconForType(typeId: string): ReactNode {
  switch (typeId.toLowerCase()) {
    case "video":
      return <Clapperboard size={20} strokeWidth={1.8} aria-hidden="true" />;
    case "upscale":
      return <Maximize2 size={20} strokeWidth={1.8} aria-hidden="true" />;
    case "image":
    default:
      return <Image size={20} strokeWidth={1.8} aria-hidden="true" />;
  }
}

export function CreatePage({ user, onLogout, pageId }: CreatePageProps) {
  const { pageId: routePageId } = useParams<{ pageId?: string }>();
  const activePageId = pageId ?? routePageId;
  const [types, setTypes] = useState<TypeItem[]>([]);
  const [loadError, setLoadError] = useState<string | null>(null);

  useEffect(() => {
    getCatalog()
      .then((catalog) => {
        const typeItems: TypeItem[] = catalog.generationTypes.map((type) => ({
          ...type,
          to: `/create/${type.id}`,
          icon: getIconForType(type.id),
        }));
        setTypes(typeItems);
      })
      .catch((caught: Error) => setLoadError(caught.message));
  }, []);

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle="Create"
      sidebar={activePageId ? "page" : "global"}
      pageId={activePageId}
      backTo={activePageId ? "/pages" : "/home"}
    >
      <header className="app-page-header">
        <div>
          <p className="eyebrow">Create</p>
          <h1 className="app-page-title">Create</h1>
          <p className="app-page-description">
            Choose a generation type to create new work.
          </p>
        </div>
      </header>
      <div className="create-sections">
        {loadError ? (
          <p className="error" role="alert">
            {loadError}
          </p>
        ) : null}
        {types.length > 0 && (
          <section className="create-section">
            <h3>Generation types</h3>
            <ul className="create-list">
              {types.map((type) => (
                <li key={type.id}>
                  <Link
                    className="create-item"
                    to={
                      activePageId
                        ? `/pages/${activePageId}${type.to}`
                        : type.to
                    }
                  >
                    <span className="create-item-icon">{type.icon}</span>
                    <span className="create-item-text">
                      <strong>{type.label}</strong>
                      <span>{TYPE_DESCRIPTIONS[type.id.toLowerCase()] ?? `Create ${type.label.toLowerCase()}.`}</span>
                      {type.providers.length > 0 && (
                        <ul className="create-provider-list">
                          {type.providers.map((provider, index) => (
                            <li key={provider.id}>
                              <span className="create-provider-name">
                                {provider.label}
                                {index === 0 && (
                                  <span className="recommended-badge">Recommended</span>
                                )}
                              </span>
                              {provider.description && (
                                <span className="create-provider-description">
                                  {provider.description}
                                </span>
                              )}
                            </li>
                          ))}
                        </ul>
                      )}
                    </span>
                    <ChevronRight
                      className="create-item-chevron"
                      size={18}
                      aria-hidden="true"
                    />
                  </Link>
                </li>
              ))}
            </ul>
          </section>
        )}
      </div>
    </AppShell>
  );
}

