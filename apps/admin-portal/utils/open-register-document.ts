// Author: Tinashe K
export async function openRegisterDocument(
  request: (path: string) => Promise<{ downloadUrl: string }>,
  id: string,
  uploaded: boolean,
) {
  const directory = uploaded ? "/api/documents/uploads/" : "/api/documents/";
  const { downloadUrl } = await request(directory + encodeURIComponent(id) + "/download");
  const link = document.createElement("a");
  link.href = downloadUrl;
  link.target = "_blank";
  link.rel = "noopener noreferrer";
  link.click();
}
