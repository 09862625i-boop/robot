# "חידון לכל השנה": after the talks are all recorded, writes (Gemini) and records a quiz for every parasha and holiday,
# in three age levels. Each question has 2 recordings: the question, and "the answer is ... + explanation".
import json, os, re, subprocess, sys, time, datetime
sys.path.insert(0, "tools")
os.environ.setdefault("TALK_MINUTES", "0")
import importlib.util
spec = importlib.util.spec_from_file_location("talks", "tools/talks_gananet.py")
# reuse the helpers (call, push, lists) without running the talks loop
src = open("tools/talks_gananet.py", encoding="utf-8").read().split("# ---- the calendar")[0]
G = {}; exec(src, G)
call, push, PARASHOT, HAGIM, TXT, TTS = G["call"], G["push"], G["PARASHOT"], G["HAGIM"], G["TXT"], G["TTS"]
LIMIT = float(os.environ.get("QUIZ_MINUTES", "240")) * 60; T0 = time.time()
try: talks = json.load(open("gananet/talks/index.json", encoding="utf-8"))
except Exception: talks = {}
if sum(1 for k, x in talks.items() if k != "_fixes" and x.get("mp3")) < 2 * (len(PARASHOT) + len(HAGIM)):
    print("quiz: waiting until all the talks are recorded"); sys.exit(0)
AGES = [("3-5", "kid", "ילדים בגיל 3–5: שאלות קלות מאוד, תשובה של מילה או שתיים"),
        ("6-8", "kid", "ילדים בגיל 6–8: שאלות פשוטות על הסיפור והדמויות"),
        ("9-12", "big", "ילדים בגיל 9–12: שאלות על פרטים, פסוקים ורש\"י מוכר")]
STY = {"kid": "Read aloud in Hebrew, in a warm male voice, modern Israeli pronunciation, like a kind cheder teacher asking young children a quiz question: happy, clear, a bit slow. Read exactly as written, following every vowel mark:",
       "big": "Read aloud in Hebrew, in a male voice, modern Israeli pronunciation, like a friendly avrech quizzing older boys: clear, lively, normal pace. Read exactly as written, following every vowel mark:"}
def ask(name, kind, who):
    what = ("פרשת " + name) if kind == "p" else ("החג " + name)
    return ("כתוב חידון של 5 שאלות על " + what + ", עבור " + who + ". דיוק מוחלט: רק עובדות מהפסוקים, מרש\"י ומחז\"ל מוכרים; שאל רק שאלות שאתה בטוח לגמרי בתשובתן; לשאלה יש תשובה אחת ברורה. "
            "צניעות וטהרת הלשון חובה מוחלטת: שום שאלה, מילה או רמז שאינם צנועים; בנושאים רגישים בפרשה (כמו יהודה ותמר, אשת פוטיפר, דינה, עריות, נגעים, טומאת אישה, סוטה) – אל תשאל עליהם בכלל. בלי תיאורים מפחידים ובלי לשון הרע. "
            "החזר JSON בלבד, בלי שום טקסט נוסף: [{\"q\":\"השאלה\",\"a\":\"התשובה הקצרה\",\"accept\":[\"ניסוחים נוספים שמתקבלים, כולל מספר בספרות אם התשובה מספר\"],"
            "\"hint\":\"רמז קצר\",\"explain\":\"הסבר של משפט אחד, עם הפסוק אם יש\",\"q_n\":\"השאלה בניקוד מלא\",\"ans_n\":\"התשובה היא ...  + ההסבר, בניקוד מלא, מספרים במילים\"}]")
os.makedirs("gananet/quiz", exist_ok=True)
try: Q = json.load(open("gananet/quiz/index.json", encoding="utf-8"))
except Exception: Q = {}
# ---- small text corrections from Claude (gananet/quiz_fix.json) ----
try: FD = set(json.load(open("gananet/quiz/fixes_done.json", encoding="utf-8")))
except Exception: FD = set()
try:
    for fx in json.load(open("gananet/quiz_fix.json", encoding="utf-8")):
        fid = fx["key"] + "|" + str(fx["i"]) + "|" + fx["field"] + "|" + fx["new"]
        if fid in FD or fx["key"] not in Q: continue
        x = Q[fx["key"]]["qs"][fx["i"]]
        if fx["old"] in str(x.get(fx["field"], "")):
            x[fx["field"]] = x[fx["field"]].replace(fx["old"], fx["new"])
            if fx.get("rerecord"):      # spoken text changed – record again
                for k in ("qf", "af"): x.pop(k, None)
        FD.add(fid)
    json.dump(sorted(FD), open("gananet/quiz/fixes_done.json", "w", encoding="utf-8"), ensure_ascii=False)
    json.dump(Q, open("gananet/quiz/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
except FileNotFoundError: pass
except Exception as ex: G["errs"].append("quiz fix: " + str(ex)[:100])
slug = lambda n: re.sub(r"[^\w]+", "_", n).strip("_")
def rec(text, v, f):
    if os.path.exists("gananet/quiz/" + f): return f
    pcm = call(TTS, {"contents": [{"parts": [{"text": STY[v] + "\n" + text}]}],
          "generationConfig": {"responseModalities": ["AUDIO"], "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": "Charon"}}}}}, "audio")
    open("/tmp/q.pcm", "wb").write(pcm)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "/tmp/q.pcm", "-b:a", "48k", "gananet/quiz/" + f], check=True)
    return f
made = 0; errs = G["errs"]; stop = False
for kind, n in [("p", x) for x in PARASHOT] + [("h", x) for x in HAGIM]:
    if stop: break
    for age, v, who in AGES:
        if time.time() - T0 > LIMIT: stop = True; break
        key = n + "|" + age
        try:
            if key not in Q:
                t = call(TXT, {"contents": [{"parts": [{"text": ask(n, kind, who)}]}], "generationConfig": {"temperature": 0.3}}, "text")
                qs = json.loads(re.search(r"\[[\s\S]*\]", t).group(0))
                Q[key] = {"kind": kind, "name": n, "age": age, "v": v, "qs": [x for x in qs if x.get("q") and x.get("a")][:5]}
            for i, x in enumerate(Q[key]["qs"]):
                b = slug(n) + "_" + age.replace("-", "") + "_" + str(i)
                if not x.get("qf"): x["qf"] = rec(x.get("q_n") or x["q"], v, b + "q.mp3"); made += 1
                if not x.get("af"): x["af"] = rec(x.get("ans_n") or ("התשובה היא " + x["a"] + ". " + x.get("explain", "")), v, b + "a.mp3"); made += 1
            json.dump(Q, open("gananet/quiz/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
            if made and made % 20 < 2: push()
        except Exception as ex:
            errs.append(key + ": " + str(ex)[:120])
            if "all keys" in str(ex): stop = True; break
json.dump(Q, open("gananet/quiz/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
done = sum(1 for e in Q.values() for x in e["qs"] if x.get("af"))
with open("gananet/quiz/log.txt", "a", encoding="utf-8") as fo:
    fo.write(datetime.datetime.utcnow().isoformat()[:16] + f" recorded={made} questions_ready={done} sets={len(Q)}/{3*(len(PARASHOT)+len(HAGIM))}\n")
    for x in list(dict.fromkeys(errs))[-8:]: fo.write("   " + x + "\n")
push()
