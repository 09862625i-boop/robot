# narration for the welfare/supported-housing video: reads sarton/lines.json, adds full niqqud with Gemini, records each line (Gemini TTS)
# one narrator voice. Lines already recorded are skipped – run again to finish.
import base64, hashlib, json, os, re, subprocess, sys, time, urllib.request, urllib.error
KEYS = [k for k in re.split(r"[,\s;]+", os.environ.get("GEMINI_KEYS", "")) if k.strip()]
if not KEYS: print("no GEMINI_KEYS"); sys.exit(0)
TTS_MODELS = ["gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts", "gemini-2.5-pro-preview-tts"]
TXT_MODELS = ["gemini-flash-latest", "gemini-3-flash-preview", "gemini-2.5-flash"]
VOICE = "Puck"
STYLE = {
 "prob": ("Read aloud in Hebrew, with modern Israeli pronunciation, as an energetic, charismatic Israeli male presenter of a startup promo video. "
          "This part describes a real problem: sound warm, human and empathetic, expressive and lively, with natural rises and falls and "
          "emphasis on key words, like telling a friend a true story. Never flat, never robotic. Read exactly as written, following every vowel mark:"),
 "hype": ("Read aloud in Hebrew, with modern Israeli pronunciation, as an enthusiastic, charismatic Israeli male presenter of an exciting startup product launch video. "
          "Sound excited, upbeat, smiling and confident, full of energy and optimism, dynamic pace, strong emphasis on key words, "
          "persuasive like a great commercial. Never flat, never robotic. Read exactly as written, following every vowel mark:")}
NIQ = ("הוסף ניקוד מלא ומדויק לטקסט העברי הבא, לפי ההגייה הישראלית המקובלת בעברית מדוברת עכשווית. "
       " אל תשנה שום מילה, סימן או מספר – רק הוסף ניקוד. "
       "מספרים כתובים בספרות – כתוב אותם במילים מנוקדות. החזר רק את הטקסט המנוקד, בלי שום הסבר:\n")
dead = set(); ki = 0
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
                    if c == 429 and re.search(r"day|Day|limit: 0", msg): dead.add((k, m)); break
                    if c == 429: time.sleep(30); continue
                    if c in (500, 503): time.sleep(5); continue
                    dead.add((k, m)); print("  ", m, c, msg[:150]); break
                except Exception as e:
                    print("  err", e); time.sleep(3)
    raise RuntimeError("all keys/models failed")
def niqqud(t):
    r = call(TXT_MODELS, {"contents": [{"parts": [{"text": NIQ + t}]}], "generationConfig": {"temperature": 0}}, "text")
    plain = lambda s: re.sub(r"[֑-ׇ]", "", s)
    return r if len(plain(r)) > 0.6 * len(t) else t        # if the model changed too much – keep the plain text
os.makedirs("sarton/audio", exist_ok=True)
lines = json.load(open("sarton/lines.json", encoding="utf-8"))
try: idx = json.load(open("sarton/audio/index.json", encoding="utf-8"))
except Exception: idx = {}
fix = {}
try: fix = json.load(open("sarton/fix.json", encoding="utf-8"))     # hand corrections: {"text": "מנוקד נכון"}
except Exception: pass
done = fail = 0
for L in lines:
    key = L["v"] + "|" + L["t"]
    name = hashlib.md5(key.encode()).hexdigest()[:12] + ".mp3"
    if key in idx and os.path.exists("sarton/audio/" + idx[key]["f"]) and not L.get("redo"): continue
    try:
        nq = fix.get(L["t"]) or niqqud(L["t"])
        pcm = call(TTS_MODELS, {"contents": [{"parts": [{"text": STYLE.get(L["v"], STYLE["hype"]) + "\n" + nq}]}],
              "generationConfig": {"responseModalities": ["AUDIO"], "speechConfig": {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": VOICE}}}}}, "audio")
        open("/tmp/a.pcm", "wb").write(pcm)
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", "24000", "-ac", "1", "-i", "/tmp/a.pcm", "-b:a", "48k", "sarton/audio/" + name], check=True)
        idx[key] = {"f": name, "n": nq}; done += 1; print("ok", L["v"], L["t"][:40])
        if done % 10 == 0: json.dump(idx, open("sarton/audio/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
    except Exception as e:
        fail += 1; print("fail", L["t"][:40], e)
        if fail > 5 and "all keys" in str(e): break      # today's quota is over – the rest tomorrow
json.dump(idx, open("sarton/audio/index.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
print("recorded", done, "total", len(idx), "of", len(lines))
