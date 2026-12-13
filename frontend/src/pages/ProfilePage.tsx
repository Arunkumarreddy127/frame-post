import { FormEvent, useContext, useEffect, useState } from "react";
import { API_BASE_URL } from "../api";
import { AccountLayout } from "../components/AccountLayout";
import { AppShell } from "../components/AppShell";
import { UserAvatar } from "../components/UserInfo";
import { UserUpdateContext } from "../components/UserContext";
import type { ShellRouteProps, User } from "../types";

const MAX_IMAGE_SIZE = 5 * 1024 * 1024;

export function ProfilePage({ user, onLogout }: ShellRouteProps) {
  const updateUser = useContext(UserUpdateContext);
  const [displayName, setDisplayName] = useState(user.username);
  const [email, setEmail] = useState(user.email ?? "");
  const [image, setImage] = useState<File | null>(null);
  const [removeImage, setRemoveImage] = useState(false);
  const [previewUrl, setPreviewUrl] = useState<string | null>(
    user.profileImageUrl ?? null,
  );
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState(false);
  const isGoogle = user.authProvider === "google";

  useEffect(() => {
    if (!image) {
      setPreviewUrl(removeImage ? null : (user.profileImageUrl ?? null));
      return;
    }
    const objectUrl = URL.createObjectURL(image);
    setPreviewUrl(objectUrl);
    return () => URL.revokeObjectURL(objectUrl);
  }, [image, removeImage, user.profileImageUrl]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving) return;
    setError("");
    setSaved(false);
    setSaving(true);
    try {
      const body = new FormData();
      body.set("displayName", displayName);
      if (!isGoogle) body.set("email", email);
      if (image) body.set("profileImage", image);
      if (removeImage) body.set("removeProfileImage", "true");
      const response = await fetch(`${API_BASE_URL}/api/auth/me`, {
        method: "PUT",
        credentials: "include",
        body,
      });
      if (!response.ok) {
        const payload = await response.json().catch(() => null);
        throw new Error(payload?.message ?? "Unable to save profile");
      }
      const updated: User = await response.json();
      updateUser?.(updated);
      setImage(null);
      setRemoveImage(false);
      setSaved(true);
    } catch (requestError) {
      setError(
        requestError instanceof Error
          ? requestError.message
          : "Unable to save profile",
      );
    } finally {
      setSaving(false);
    }
  }

  return (
    <AppShell
      user={user}
      onLogout={onLogout}
      pageTitle="Profile"
      sidebar="global"
      chatPanel={false}
    >
      <AccountLayout>
<section className="panel form-panel">
        <div>
          <p className="eyebrow">Account</p>
          <h2 className="app-page-title">Profile</h2>
          <p className="status form-intro app-page-description">
            Update how your name and picture appear in Framepost.
          </p>
        </div>
        <form onSubmit={submit} className="page-form">
          <div className="page-profile-image-field">
            <span className="field-label-row">Profile picture</span>
            <div className="page-profile-image-control">
              <UserAvatar
                username={displayName.trim() || user.username}
                profileImageUrl={previewUrl}
                className="profile-avatar-preview"
              />
              <div className="page-profile-image-actions">
                <label className="secondary-button page-profile-image-picker">
                  Choose image
                  <input
                    type="file"
                    accept="image/jpeg,image/png,image/webp,image/gif"
                    onChange={(event) => {
                      const selected = event.currentTarget.files?.[0] ?? null;
                      if (selected && selected.size > MAX_IMAGE_SIZE) {
                        setError("Profile picture must be 5 MB or smaller");
                        event.currentTarget.value = "";
                        return;
                      }
                      setError("");
                      setImage(selected);
                      setRemoveImage(false);
                    }}
                  />
                </label>
                {previewUrl ? (
                  <button
                    className="secondary-button"
                    type="button"
                    onClick={() => {
                      setImage(null);
                      setRemoveImage(true);
                    }}
                  >
                    Remove image
                  </button>
                ) : null}
                <small>JPEG, PNG, WebP or GIF. Maximum 5 MB.</small>
              </div>
            </div>
          </div>
          {user.loginName && (
            <label>
              <span className="field-label-row">
                Username
                <small>Cannot be changed</small>
              </span>
              <input value={user.loginName} disabled readOnly />
            </label>
          )}
          <label>
            <span className="field-label-row">
              Display name
              <small>{displayName.length}/60</small>
            </span>
            <input
              value={displayName}
              onChange={(event) => setDisplayName(event.target.value)}
              required
              maxLength={60}
            />
          </label>
          <label>
            <span className="field-label-row">
              Email
              {isGoogle && <small>Managed by Google</small>}
            </span>
            <input
              type="email"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              disabled={isGoogle}
              maxLength={254}
            />
          </label>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          {saved && (
            <p className="status" role="status">
              Profile saved.
            </p>
          )}
          <div className="page-form-actions">
            <button className="primary-button" type="submit" disabled={saving}>
              {saving ? "Saving..." : "Save changes"}
            </button>
          </div>
        </form>
      </section>
</AccountLayout>
    </AppShell>
  );
}
