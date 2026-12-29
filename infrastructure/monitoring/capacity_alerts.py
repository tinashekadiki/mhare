"""Render Grafana-managed College disk alerts for the provisioned folder. Author: Tinashe K"""
import json

SOURCE = "emhare-prometheus"


def rules(folder):
    for mount, panel in (("/home", 21), ("/var", 23), ("/", 25)):
        for severity, threshold in (("target", 60), ("warning", 75), ("critical", 85)):
            name = mount[1:] or "root"
            query = f'last_over_time(college_filesystem_used_percent{{job="college-host",mountpoint="{mount}"}}[90s])'
            yield {
                "uid": f"college-{name}-{severity}", "title": f"College {mount} disk usage ≥ {threshold}%",
                "folderUID": folder, "ruleGroup": "College storage", "condition": "B",
                "for": "0s" if severity == "target" else "1m", "noDataState": "NoData", "execErrState": "Error",
                "labels": {"severity": severity, "environment": "TEST"},
                "annotations": {"summary": f"College {mount} is at least {threshold}% used",
                                "__dashboardUid__": "emhare-fleet", "__panelId__": str(panel)},
                "data": [
                    {"refId": "A", "queryType": "", "relativeTimeRange": {"from": 180, "to": 0},
                     "datasourceUid": SOURCE,
                     "model": {"refId": "A", "expr": query, "instant": True, "range": False,
                               "datasource": {"type": "prometheus", "uid": SOURCE},
                               "intervalMs": 1000, "maxDataPoints": 43200}},
                    {"refId": "B", "queryType": "", "relativeTimeRange": {"from": 0, "to": 0},
                     "datasourceUid": "__expr__",
                     "model": {"refId": "B", "type": "math", "expression": f"$A >= {threshold}",
                               "datasource": {"type": "__expr__", "uid": "__expr__"},
                               "intervalMs": 1000, "maxDataPoints": 43200}}
                ]
            }


if __name__ == "__main__":
    import sys
    print(json.dumps(list(rules(sys.argv[1])), indent=2))
