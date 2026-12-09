# makes the recorded voice of "הגננת": reads gananet/lines.json, adds full niqqud with Gemini, records each line (Gemini TTS)
# kid lines = warm cheder-teacher voice, big lines = calm avrech voice. Lines already recorded are skipped – run again to finish.
import base64, hashlib, json, os, re, subprocess, sys, time, urllib.request, urllib.error
KEYS = [k for k in re.split(r"[,\s;]+", os.environ.get("GEMINI_KEYS", "")) if k.strip()]
if not KEYS: print("no GEMINI_KEYS"); sys.exit(0)
TTS_MODELS = ["gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts"]
TXT_MODELS = ["gemini-3.5-flash-lite", "gemini-flash-lite-latest", "gemini-3.5-flash", "gemini-flash-latest"]
VOICE = "Charon"
STYLE = {
 "kid": ("Read aloud in Hebrew, in a warm male voice, with modern Israeli pronunciation, like a kind cheder teacher (melamed) "
         "talking to small children: happy, clear, a bit slow, lively and encouraging, with a light sing-song. "
         "Read exactly as written, following every vowel mark:"),
 "big": ("Read aloud in Hebrew, in a male voice, with modern Israeli pronunciation, like a yeshiva avrech talking to older boys: "
         "calm, clear, friendly, normal pace, not childish. Read exactly as written, following every vowel mark:")}
NIQ = ("הוסף ניקוד מלא ומדויק לטקסט העברי הבא, לפי הדקדוק והמסורת (למשל: מִקֵּץ, פַּרְעֹה, וַיִּגַּשׁ, וַיְחִי, יְהוּדָה, מְנַשֶּׁה, אֶפְרַיִם). "
       "ניקוד לפי ההגייה הישראלית המקובלת בלימוד תורה לילדים. אל תשנה שום מילה, סימן או מספר – רק הוסף ניקוד. "
       "מספרים כתובים בספרות – כתוב אותם במילים מנוקדות. החזר רק את הטקסט המנוקד, בלי שום הסבר:\n")
dead = set(); ki = 0; errs = []
def call(models, body, want):
    global ki
    for rnd in range(len(KEYS)):
        k = KEYS[(ki + rnd) % len(KEYS)]
        for m in models:
            if (k, m) in dead: continue
            for attempt in range(3):
                req = urllib.request.Request("https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent",
                        data=json.dumps(body).encode(), headers={"content-type": "application/json", "x-goog-api-key": k})
                try:
                    d = json.loads(urllib.request.urlopen(req, timeout=180).read())
                    for p in d.get("candidates", [{}])[0].get("content", {}).get("parts", []):
                        if want == "audio" and "inlineData" in p: ki = (ki + rnd) % len(KEYS); return base64.b64decode(p["inlineData"]["data"])
                        if want == "text" and p.get("text"): ki = (ki + rnd) % len(KEYS); return p["text"].strip()
                    continue
                except urllib.error.HTTPError as e:
                    msg = e.read().decode("utf-8", "ignore"); c = e.code
                    if c == 429 and re.search(r"day|Day|limit: 0", msg): dead.add((k, m)); errs.append(m + " quota: " + msg[:160]); break
                    if c == 429: dead.add((k, m)); errs.append(m + " busy 429"); break   # don't wait – try the next key
                    if c in (500, 503): time.sleep(5); continue
                    dead.add((k, m)); print("  ", m, c, msg[:150]); errs.append(m + " " + str(c) + " " + msg[:200]); break
                except Exception as e:
                    print("  err", e); time.sleep(3)
    raise RuntimeError("all keys/models failed")
def niqqud(t):
    r = call(TXT_MODELS, {"contents": [{"parts": [{"text": NIQ + t}]}], "generationConfig": {"temperature": 0}}, "text")
    plain = lambda s: re.sub(r"[֑-ׇ]", "", s)
    return r if len(plain(r)) > 0.6 * len(t) else t        # if the model changed too much – keep the plain text
os.makedirs("gananet/audio", exist_ok=True)
lines = json.load(open("gananet/lines.json", encoding="utf-8"))
try: idx = json.load(open("gananet/audio/index.json", encoding="utf-8"))
except Exception: idx = {}
fix = {}
try: fix = json.load(open("gananet/fix.json", encoding="utf-8"))     # hand corrections: {"text": "מנוקד נכון"}
except Exception: pass
done = fail = 0; errs = []; T0 = time.time()
def save_push():
    # save progress to GitHub now, so nothing is lost if the run is stopped
    json.dump(idx, open("gananet/audio/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
    try:
        subprocess.run("git config user.name robi-bot; git config user.email 41898282+github-actions[bot]@users.noreply.github.com; "
                       "git add gananet tools && git commit -q -m 'gananet voice (part)' && git pull -q --rebase && git push -q", shell=True, timeout=120)
    except Exception as e: print("push err", e)
for L in lines:
    if time.time() - T0 > 45 * 60: errs.append("time limit – the rest next run"); break
    key = L["v"] + "|" + L["t"]
    name = hashlib.md5(key.encode()).hexdigest()[:12] + ".mp3"
    if key in idx and os.path.exists("gananet/audio/" + idx[key]["f"]) and not L.get("redo"): continue
    try:
        nq = L.get("n") or fix.get(L["t"]) or niqqud(L["t"])
        pcm = call(TTS_MODELS, {"contents": [{"parts": [{"text": STYLE[L["v"]] + "\n" + nq}]}],
              "generationConfig": {"responseModalities": ["AUDIO"], "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": VOICE}}}}}, "audio")
        open("/tmp/a.pcm", "wb").write(pcm)
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "/tmp/a.pcm", "-b:a", "48k", "gananet/audio/" + name], check=True)
        idx[key] = {"f": name, "n": nq}; done += 1; print("ok", L["v"], L["t"][:40])
        if done % 10 == 0: save_push()
    except Exception as e:
        fail += 1; print("fail", L["t"][:40], e); errs.append(str(e)[:200])
        if fail > 5 and "all keys" in str(e): break      # today's quota is over – the rest tomorrow
json.dump(idx, open("gananet/audio/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
print("recorded", done, "total", len(idx), "of", len(lines))
import datetime
with open("gananet/audio/log.txt", "a", encoding="utf-8") as f:
    f.write(datetime.datetime.utcnow().isoformat()[:16] + f" keys={len(KEYS)} recorded={done} total={len(idx)}/{len(lines)} fails={fail}\n")
    for e in list(dict.fromkeys(errs))[:8]: f.write("   " + e.replace("\n", " ") + "\n")
# then: the talks on the parasha / holidays (in the time that is left)
if os.path.exists("tools/talks_gananet.py"):
    subprocess.run([sys.executable, "tools/talks_gananet.py"], env=dict(os.environ, TALK_MINUTES="270"))
