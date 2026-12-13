# "שיחה על הפרשה / על החג": writes (Gemini) and records (Gemini TTS) a 3–4 minute talk for every parasha and holiday,
# a kids version (warm melamed voice) and a teens version (avrech voice). Runs every night until everything is done.
import base64, json, os, re, subprocess, sys, time, urllib.request, urllib.error, datetime
KEYS = [k for k in re.split(r"[,\s;]+", os.environ.get("GEMINI_KEYS", "")) if k.strip()]
if not KEYS: print("no GEMINI_KEYS"); sys.exit(0)
TXT = ["gemini-3.5-flash", "gemini-flash-latest", "gemini-3.5-flash-lite", "gemini-flash-lite-latest"]
TTS = ["gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts"]
VOICE = "Charon"; LIMIT = float(os.environ.get("TALK_MINUTES", "300")) * 60; T0 = time.time()
PARASHOT = ["בראשית","נח","לך לך","וירא","חיי שרה","תולדות","ויצא","וישלח","וישב","מקץ","ויגש","ויחי",
 "שמות","וארא","בא","בשלח","יתרו","משפטים","תרומה","תצוה","כי תשא","ויקהל","פקודי",
 "ויקרא","צו","שמיני","תזריע","מצורע","אחרי מות","קדושים","אמור","בהר","בחוקותי",
 "במדבר","נשא","בהעלותך","שלח","קרח","חוקת","בלק","פינחס","מטות","מסעי",
 "דברים","ואתחנן","עקב","ראה","שופטים","כי תצא","כי תבוא","נצבים","וילך","האזינו","וזאת הברכה"]
HAGIM = ["ראש השנה","יום כיפור","סוכות","חנוכה","ט\"ו בשבט","פורים","פסח","ל\"ג בעומר","שבועות"]
STY = {"kid": "Read aloud in Hebrew, in a warm male voice, modern Israeli pronunciation, like a loving cheder teacher (melamed) telling a story to young children: lively, clear, a bit slow, with feeling and small pauses. Read exactly as written, following every vowel mark:",
       "big": "Read aloud in Hebrew, in a male voice, modern Israeli pronunciation, like a warm yeshiva avrech giving a short talk to teenage boys: calm, clear, engaging, normal pace. Read exactly as written, following every vowel mark:"}
def prompt(name, kind, v):
    who = "ילדים בגיל 4–9, בשפה פשוטה מאוד, משפטים קצרים, כמו סיפור, עם התרגשות" if v == "kid" else "נערים בגיל 10–16, בשפה בהירה, עם קצת יותר עומק, דברי חז\"ל ומפרשים מוכרים"
    what = ("על פרשת " + name + ": מה קורה בפרשה (הסיפור או הנושאים העיקריים, לפי הסדר), ואחר כך מסר אחד מוסרי ומעשי לחיים") if kind == "p" else \
           ("על החג " + name + ": מה קרה, למה חוגגים, המנהגים והמצוות העיקריים, ומסר אחד מוסרי ומעשי לחיים")
    return ("כתוב שיחה קצרה " + what + ". קהל היעד: " + who + ". "
            "סגנון: רבי/מלמד חם בתלמוד תורה חרדי-דתי, ביראת שמים, מדבר ישירות אל הילדים ('ילדים יקרים'). "
            "אורך: " + ("380–450" if v == "kid" else "450–520") + " מילים (שלוש עד ארבע דקות דיבור). "
            "דיוק: רק עובדות מהפסוקים, מרש\"י ומחז\"ל מוכרים. אל תמציא מדרשים, שמות או מספרים. אם אינך בטוח – אל תכתוב את זה. "
            "צניעות וטהרת הלשון – חובה מוחלטת: אסור שום מילה, רמז או נושא שאינם צנועים. בנושאים רגישים בפרשה (כמו יהודה ותמר, אשת פוטיפר, דינה, זמרי וכזבי, עריות, נגעים בגוף, טומאה וטהרה של אישה, ממזרות, סוטה ודומיהם) – אל תספר עליהם בכלל, ודלג לנושאים אחרים בפרשה. ""בלי אלימות מפחידה ובלי תיאורים קשים (מוות, דם, עונשים) – רק במשפט עדין וקצר אם הכרחי. בלי לשון הרע על אף אדם או ציבור. בלי מחלוקות פוליטיות. "
            "את שם ה' כתוב 'הַקָּדוֹשׁ בָּרוּךְ הוּא' או 'הַשֵּׁם'. בלי כותרות, בלי סימני עיצוב, בלי אמוג'י – רק טקסט לדיבור. "
            "כתוב בניקוד מלא ומדויק על כל מילה (כדי שהקורא יבטא נכון). מספרים – במילים.")
dead = set(); ki = 0; errs = []
def call(models, body, want):
    global ki
    for rnd in range(len(KEYS)):
        k = KEYS[(ki + rnd) % len(KEYS)]
        for m in models:
            if (k, m) in dead: continue
            for attempt in range(2):
                req = urllib.request.Request("https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent",
                        data=json.dumps(body).encode(), headers={"content-type": "application/json", "x-goog-api-key": k})
                try:
                    d = json.loads(urllib.request.urlopen(req, timeout=240).read())
                    for p in d.get("candidates", [{}])[0].get("content", {}).get("parts", []):
                        if want == "audio" and "inlineData" in p: ki = (ki + rnd) % len(KEYS); return base64.b64decode(p["inlineData"]["data"])
                        if want == "text" and p.get("text"): ki = (ki + rnd) % len(KEYS); return p["text"].strip()
                    continue
                except urllib.error.HTTPError as e:
                    msg = e.read().decode("utf-8", "ignore"); c = e.code
                    if c in (500, 503): time.sleep(5); continue
                    dead.add((k, m)); errs.append(m + " " + str(c) + " " + msg[:160].replace("\n", " ")); break
                except Exception as e:
                    errs.append("err " + str(e)[:100]); time.sleep(3)
    raise RuntimeError("all keys/models failed")
def chunks(t, mx=700):
    out, cur = [], ""
    for s in re.split(r"(?<=[.!?:])\s+", t):
        if cur and len(cur) + len(s) > mx: out.append(cur); cur = s
        else: cur = (cur + " " + s).strip()
    return out + ([cur] if cur else [])
def push():
    try:
        subprocess.run("git config user.name robi-bot; git config user.email 41898282+github-actions[bot]@users.noreply.github.com; "
                       "git add gananet tools && git commit -q -m 'gananet talks (part)' && git pull -q --rebase && git push -q", shell=True, timeout=180)
    except Exception as e: print("push err", e)
# ---- the calendar (parashot + holidays, Israel) from hebcal ----
os.makedirs("gananet/talks", exist_ok=True)
try:
    cal = []
    for y in (datetime.date.today().year, datetime.date.today().year + 1):
        d = json.loads(urllib.request.urlopen("https://www.hebcal.com/hebcal?v=1&cfg=json&maj=on&min=on&mod=off&s=on&i=on&lg=he&year=" + str(y), timeout=60).read())
        for it in d.get("items", []):
            cal.append({"date": it["date"][:10], "cat": it.get("category"), "en": it.get("title"), "he": it.get("hebrew")})
    json.dump(cal, open("gananet/calendar.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
except Exception as e: errs.append("calendar " + str(e)[:100])
# ---- order: what is coming soonest first ----
items = [("p", n) for n in PARASHOT] + [("h", n) for n in HAGIM]
try:
    cal = json.load(open("gananet/calendar.json", encoding="utf-8")); today = datetime.date.today().isoformat(); soon = {}
    for c in cal:
        if c["date"] < today or re.search(r"קטן|Katan", (c.get("he") or "") + (c.get("en") or "")): continue
        for kind, n in items:
            if n not in soon and n.replace("\"", "").replace("״", "") in (c.get("he") or "").replace("\"", "").replace("״", "").replace("־", " "): soon[n] = c["date"]
    items.sort(key=lambda x: soon.get(x[1], "9999"))
except Exception as e: errs.append("order " + str(e)[:100])
try: idx = json.load(open("gananet/talks/index.json", encoding="utf-8"))
except Exception: idx = {}
# ---- corrected texts from Claude (gananet/talks_fix/*.txt): replace, add niqqud if missing, re-record ----
import hashlib
done_fix = set(idx.get("_fixes", []))
if os.path.isdir("gananet/talks_fix"):
    for fn in sorted(os.listdir("gananet/talks_fix")):
        if not fn.endswith(".txt"): continue
        t = open("gananet/talks_fix/" + fn, encoding="utf-8").read().strip(); h = hashlib.md5(t.encode()).hexdigest()
        if h in done_fix: continue
        stem = fn[:-4]; v = stem.rsplit("_", 1)[1]; name = stem.rsplit("_", 1)[0].replace("_", " ")
        key = next((k for k, e in idx.items() if k != "_fixes" and e.get("txt") == fn), None)
        if not key: key = ("h" if name in HAGIM else "p") + "|" + name + "|" + v
        try:
            if len(re.findall(r"[\u0591-\u05C7]", t)) < len(t) * 0.15:     # no niqqud yet – add it
                t = call(TXT, {"contents": [{"parts": [{"text": "הוסף ניקוד מלא ומדויק לכל מילה בטקסט הבא, לפי ההגייה הישראלית המקובלת בלימוד תורה. אל תשנה שום מילה. החזר רק את הטקסט המנוקד:\n" + t}]}], "generationConfig": {"temperature": 0}}, "text")
            open("gananet/talks/" + fn, "w", encoding="utf-8").write(t)
            e = idx.get(key, {"kind": key[0], "name": name, "v": v}); e["txt"] = fn; e.pop("mp3", None); e["checked"] = 1; e["claude_fixed"] = 1; idx[key] = e
            done_fix.add(h); idx["_fixes"] = sorted(done_fix); print("fixed", key)
        except Exception as ex: errs.append("fix " + fn + ": " + str(ex)[:100])
    json.dump(idx, open("gananet/talks/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
# corrected talks first in the recording queue
fixed_names = {e["name"] for k, e in idx.items() if k != "_fixes" and e.get("claude_fixed") and not e.get("mp3")}
items.sort(key=lambda x: 0 if x[1] in fixed_names else 1)
slug = lambda n: re.sub(r"[^\w]+", "_", n).strip("_")
wrote = rec = 0
for kind, n in items:
    for v in ("kid", "big"):
        if time.time() - T0 > LIMIT: break
        key = kind + "|" + n + "|" + v; f = slug(n) + "_" + v
        e = idx.get(key, {"kind": kind, "name": n, "v": v})
        try:
            if not e.get("txt"):
                t = call(TXT, {"contents": [{"parts": [{"text": prompt(n, kind, v)}]}], "generationConfig": {"temperature": 0.4}}, "text")
                t = re.sub(r"[*#_>`]", "", t).strip()
                # automatic check: modesty, age, accuracy – fix before recording
                chk = call(TXT, {"contents": [{"parts": [{"text": "אתה עורך תוכן קפדן לתלמוד תורה חרדי. בדוק את השיחה הבאה ל" + ("ילדים קטנים" if v == "kid" else "בני נוער") + ": "
                      "1) צניעות – אין שום מילה, רמז או נושא לא צנוע; 2) מתאים לגיל; 3) עובדות מדויקות לפי הפסוקים, רש\"י וחז\"ל; 4) בלי תיאורים מפחידים ובלי לשון הרע. "
                      "אם הכול תקין – החזר רק את המילה: תקין. אם יש בעיה – החזר את כל השיחה המתוקנת בלבד, בניקוד מלא, בלי הסברים.\n\n" + t}]}], "generationConfig": {"temperature": 0}}, "text")
                if chk.strip().strip(".") != "תקין" and len(chk) > 0.6 * len(t): t = re.sub(r"[*#_>`]", "", chk).strip(); e["fixed"] = 1
                e["checked"] = 1
                open("gananet/talks/" + f + ".txt", "w", encoding="utf-8").write(t); e["txt"] = f + ".txt"; idx[key] = e; wrote += 1
            if not e.get("mp3"):
                t = open("gananet/talks/" + e["txt"], encoding="utf-8").read(); pcm = b""
                for c in chunks(t):
                    pcm += call(TTS, {"contents": [{"parts": [{"text": STY[v] + "\n" + c}]}],
                          "generationConfig": {"responseModalities": ["AUDIO"], "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": VOICE}}}}}, "audio") + b"\0\0" * 9600
                open("/tmp/t.pcm", "wb").write(pcm)
                subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "/tmp/t.pcm", "-b:a", "48k", "gananet/talks/" + f + ".mp3"], check=True)
                e["mp3"] = f + ".mp3"; e["sec"] = round(len(pcm) / 48000); idx[key] = e; rec += 1; print("rec", key)
                json.dump(idx, open("gananet/talks/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
                if rec % 3 == 0: push()
        except Exception as ex:
            errs.append(key + ": " + str(ex)[:120]); idx[key] = e
            if "all keys" in str(ex): break
    else: continue
    break
json.dump(idx, open("gananet/talks/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
with open("gananet/talks/log.txt", "a", encoding="utf-8") as fo:
    fo.write(datetime.datetime.utcnow().isoformat()[:16] + f" keys={len(KEYS)} wrote={wrote} recorded={rec} done={sum(1 for k, x in idx.items() if k != '_fixes' and x.get('mp3'))}/{len(items)*2}\n")
    for x in list(dict.fromkeys(errs))[:10]: fo.write("   " + x + "\n")
push()
# when all the talks are done: the year-round quizzes
if os.path.exists("tools/quiz_gananet.py") and __name__ == "__main__" and sum(1 for k, x in idx.items() if k != "_fixes" and x.get("mp3")) >= 2 * len(items) and time.time() - T0 < LIMIT:
    subprocess.run([sys.executable, "tools/quiz_gananet.py"], env=dict(os.environ, QUIZ_MINUTES=str(int((LIMIT - (time.time() - T0)) / 60))))
