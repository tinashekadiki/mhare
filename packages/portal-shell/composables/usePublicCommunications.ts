import { gatewayBaseUrl, gatewayFetch } from "@emhare/portal-shell/utils/gateway";
import type {
  PublicCommunicationHome,
  PublicCommunicationItem,
} from "@emhare/portal-shell/types/communications";

export function usePublicCommunications() {
  const auth = useEmhareAuth();
  const apiBase = gatewayBaseUrl();

  function home() {
    return gatewayFetch<PublicCommunicationHome>("/api/communications/public/home");
  }

  function item(slug: string) {
    return gatewayFetch<PublicCommunicationItem>(
      `/api/communications/public/items/${encodeURIComponent(slug)}`,
    );
  }

  function calendarUrl(slug: string) {
    return `${apiBase}/api/communications/public/events/${encodeURIComponent(slug)}/calendar.ics`;
  }

  function mediaUrl(assetId: string) {
    return `${apiBase}/api/communications/public/media/${encodeURIComponent(assetId)}`;
  }

  async function recordAuthenticatedRead(publicationId: string) {
    await auth.loadUser();
    if (!auth.accessToken.value) {
      return;
    }
    await gatewayFetch(`/api/communications/publications/${publicationId}/read`, {
      method: "PUT",
      headers: { Authorization: `Bearer ${auth.accessToken.value}` },
    });
  }

  return { home, item, calendarUrl, mediaUrl, recordAuthenticatedRead };
}
