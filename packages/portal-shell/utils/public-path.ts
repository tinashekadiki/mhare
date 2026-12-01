// Author: Tinashe K
export function publicMountPath() {
  return (import.meta.env.VITE_EMHARE_MOUNT_PATH ?? "").replace(/\/$/, "");
}

export function mountedPublicPath(path: string) {
  if (!path.startsWith("/") || path.startsWith("//")) return path;
  return publicMountPath() + path;
}
