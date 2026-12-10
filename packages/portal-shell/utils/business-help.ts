// Author: Tinashe K
import routes from "../content/business-help-routes.json";

type BusinessProcessArticle = {
  id: string;
  title: string;
  path: string;
  steps: string[];
  outcome: string;
  detailRoutes?: string[];
  illustration?: { file: string; alt: string; caption: string };
};
export type BusinessHelpTopic = {
  id: string;
  title: string;
  audience: string;
  owner: string;
  reviewedOn: string;
  summary: string;
  troubleshooting: string;
  guides: { title: string; path: string }[];
  processes: BusinessProcessArticle[];
};
const articleRoutes = routes.map((route) => ({
  ...route,
  destination: "/help?topic=" + route.topic + "#" + route.process,
}));

export function contextualHelpDestination(audience: string, currentPath: string) {
  const path = currentPath.replace(/\/$/, "") || "/";
  const articles = articleRoutes.filter((article) => article.audience === audience);
  const direct = articles.find((article) => article.path === path);
  if (direct) return direct.destination;
  const parts = path.split("/");
  const detail = articles.find((article) =>
    article.detailRoutes.some((pattern) => {
      const segments = pattern.split("/");
      return (
        segments.length === parts.length &&
        segments.every((segment, index) => segment === parts[index] || segment.startsWith("["))
      );
    }),
  );
  return detail?.destination ?? "/help";
}
