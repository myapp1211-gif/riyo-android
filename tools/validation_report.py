"""Riyo real-device validation report (aggregates only).

Reads a riyo.db pulled from the phone (tools/pull_device_db.ps1) and prints counts plus
false-positive / false-negative candidates. It never selects title, text, sender or any other
message content, so the output can be shared for analysis without exposing notifications.
Mirrors the rules in app/src/main/java/com/riyo/app/domain/engine/ValidationMetrics.kt.

Usage:  py tools/validation_report.py <path-to-riyo.db> [--now-ms <epoch ms>]
"""
import sqlite3
import sys
import time
from collections import Counter

MIN = 60_000
HOUR = 60 * MIN
DAY = 24 * HOUR
QUICK_OPEN = 5 * MIN
IMPORTANT = {"CRITICAL", "IMPORTANT"}
REVIEW_EVENTS = {"DEBIT", "UPI_REQUEST", "CARD_DUE", "BILL_DUE", "EMI_DUE", "AUTOPAY", "PAYMENT_FAILED",
                 "SUSPICIOUS", "TRAVEL_CHANGE", "MEETING_CHANGE"}
REVIEW_SPACES = {"FINANCE", "TRAVEL_DELIVERY", "CALENDAR"}

# Only non-content columns. Adding title/text/sender here would defeat the purpose.
COLUMNS = ["id", "appName", "packageName", "postedAt", "category", "priorityLevel", "isPinned", "feedback",
           "isDemo", "eventType", "eventDueAt", "shadeReaction", "reactedAt"]
V3_COLUMNS = ["attentionState", "categorySource", "systemCategory"]


def effective_state(r, now):
    stored = r.get("attentionState") or "OPEN"
    if stored != "OPEN":
        return stored
    if r["eventType"] == "OTP":
        return "EXPIRED" if now > r["postedAt"] + 10 * MIN else "OPEN"
    if r["isPinned"]:
        return "OPEN"
    expires = r["postedAt"] + 2 * DAY
    if r["eventDueAt"] is not None:
        expires = max(expires, r["eventDueAt"] + DAY)
    return "EXPIRED" if now > expires else "OPEN"


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    db = sqlite3.connect(sys.argv[1])
    now = int(sys.argv[sys.argv.index("--now-ms") + 1]) if "--now-ms" in sys.argv else int(time.time() * 1000)

    have = {row[1] for row in db.execute("PRAGMA table_info(notifications)")}
    cols = COLUMNS + [c for c in V3_COLUMNS if c in have]
    version = db.execute("PRAGMA user_version").fetchone()[0]
    rows = [dict(zip(cols, r)) for r in db.execute(f"SELECT {', '.join(cols)} FROM notifications WHERE isDemo = 0")]

    print(f"Riyo validation report  (schema v{version}, {len(rows)} stored notifications)")
    if rows:
        first, last = min(r["postedAt"] for r in rows), max(r["postedAt"] for r in rows)
        print(f"Window: {time.strftime('%Y-%m-%d %H:%M', time.localtime(first / 1000))} .. "
              f"{time.strftime('%Y-%m-%d %H:%M', time.localtime(last / 1000))}")

    tables = {t[0] for t in db.execute("SELECT name FROM sqlite_master WHERE type='table'")}
    if "daily_stats" in tables:
        s = db.execute("SELECT SUM(captured), SUM(ignoredByPolicy), SUM(filteredAtSource), SUM(grouped) FROM daily_stats").fetchone()
        print(f"\nPIPELINE  captured={s[0] or 0}  ignored_by_policy={s[1] or 0}  skipped_by_listener={s[2] or 0}  grouped={s[3] or 0}")

    def table(title, counter):
        print(f"\n{title}")
        for k, v in counter.most_common():
            print(f"  {str(k):<22} {v}")

    table("BY SPACE", Counter(r["category"] for r in rows))
    table("BY LEVEL", Counter(r["priorityLevel"] for r in rows))
    table("EVENTS", Counter(r["eventType"] for r in rows if r["eventType"]))
    table("STATE", Counter(effective_state(r, now) for r in rows))
    print(f"\nFEEDBACK  up={sum(r['feedback'] == 1 for r in rows)}  down={sum(r['feedback'] == -1 for r in rows)}  "
          f"moved_by_user={sum(r.get('categorySource') == 'OVERRIDE' for r in rows)}")

    def line(r, why):
        return f"  #{r['id']:<5} {r['appName'][:20]:<20} {r['category']:<16} {r['priorityLevel']:<9} {r['eventType'] or '-':<15} {why}"

    fp, fn, review = [], [], []
    for r in rows:
        if r["priorityLevel"] in IMPORTANT:
            if r.get("attentionState") == "DISMISSED" or r["feedback"] == -1:
                fp.append(line(r, "marked not important"))
            elif r["shadeReaction"] == 2:
                fp.append(line(r, "swiped away unopened"))
        else:
            quick = r["shadeReaction"] == 1 and r["reactedAt"] and r["reactedAt"] - r["postedAt"] <= QUICK_OPEN
            if r["feedback"] == 1:
                fn.append(line(r, "marked useful"))
            elif r["isPinned"]:
                fn.append(line(r, "kept in Attention"))
            elif quick:
                fn.append(line(r, "opened within 5 min"))
            if not r["isPinned"] and (r["eventType"] in REVIEW_EVENTS or (r["category"] in REVIEW_SPACES and r["priorityLevel"] != "NOISE")):
                review.append(line(r, "below Important: check"))

    for title, lst in (("FALSE-POSITIVE CANDIDATES", fp), ("FALSE-NEGATIVE CANDIDATES", fn),
                       ("REVIEW: MONEY / TRAVEL / CALENDAR BELOW IMPORTANT", review)):
        print(f"\n{title} ({len(lst)})")
        print("\n".join(lst) if lst else "  none")


if __name__ == "__main__":
    main()
