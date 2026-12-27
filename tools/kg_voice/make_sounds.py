"""Makes the words of the KG pages in Mithu's voice: make_sounds.py LANGUAGE VOICE_DIR RECOGNISER_DIR OUT_DIR [WORD...]

The voice is unclear on a single word, but clear in a sentence. So a whole sentence is made, and only its last word is
kept. Several sentences and cuts are tried, and the one our own recogniser understands best is taken. report_LANGUAGE.tsv
lists what was understood, with the least sure ones first: listen to those.

Needs ffmpeg and: pip install numpy onnxruntime sherpa-onnx. VOICE_DIR is the voice pack tts-kokoro-v1.
sounds.tsv: language, text as in LittleLessons, sounds as made by Phonemizer, and for a letter its word.
"""
import difflib, os, re, subprocess, sys, unicodedata
import numpy as np, onnxruntime, sherpa_onnx

RATE, FRAME = 24_000, 240  # 10 ms
SPEAKER = 32  # the voice of KokoroTtsEngine
QUIET = 0.015  # of the loudest moment
SHORTEST = 0.30  # seconds; less is only the end of a word
LEAD_INS = {
    "en": ["lˈɪsən tə mˌi nˈW. ", "kæn jˈu sˈA ðˈɪs wˈɜɹd? ", "lˈɪsən tə mˌi nˈW, "],
    "hi": ["nəmˈʌsteː, cˈʌloː pˈʌr.ʰteː hɛ̃. ", "nəmˈʌsteː, cˈʌloː pˈʌr.ʰteː hɛ̃, ", "cˈʌloː pˈʌr.ʰteː hɛ̃. "],
}
SPEEDS = [0.70, 0.75]  # slower than KokoroTtsEngine, because it is one word only
# How the recogniser may write a word that was said well.
SAME_SOUND = {text: name for name, texts in {
    "one": "1 won", "two": "2 to too", "three": "3", "four": "4 for", "five": "5", "six": "6", "seven": "7", "eight": "8 ate",
    "nine": "9", "ten": "10", "eleven": "11", "twelve": "12", "thirteen": "13", "fourteen": "14", "fifteen": "15", "sixteen": "16",
    "seventeen": "17", "eighteen": "18", "nineteen": "19", "twenty": "20", "sun": "son", "nose": "knows nows",
    "b": "be bee", "c": "see sea", "d": "dee", "g": "gee", "i": "eye aye", "j": "jay", "k": "kay", "l": "ell", "m": "em", "n": "en",
    "o": "oh", "p": "pea", "q": "cue queue", "r": "are", "s": "ess", "t": "tea", "u": "you", "y": "why",
}.items() for text in texts.split()}
language, voice_dir, recogniser_dir, out_dir = sys.argv[1:5]
only = sys.argv[5:]  # words to make again; all when empty

tokens = {}
for line in open(voice_dir + "/tokens.txt", encoding="utf8"):
    symbol, number = line.rstrip("\n").rsplit(" ", 1)
    tokens[symbol] = int(number)
styles = np.fromfile(voice_dir + "/voices.bin", dtype=np.float32).reshape(-1, 510, 256)
options = onnxruntime.SessionOptions()
options.intra_op_num_threads = 4
voice = onnxruntime.InferenceSession(voice_dir + "/model.onnx", options, providers=["CPUExecutionProvider"])
recogniser = sherpa_onnx.OfflineRecognizer.from_nemo_ctc(
    model=recogniser_dir + "/model.int8.onnx", tokens=recogniser_dir + "/tokens.txt", num_threads=2)


def say(sounds, speed):
    ids = [0] + [tokens[c] for c in sounds if c in tokens] + [0]
    return voice.run(None, {"tokens": np.array([ids], np.int64), "style": styles[SPEAKER][len(ids) - 2][None],
                            "speed": np.array([speed], np.float32)})[0].reshape(-1)


def hear(samples):
    room = np.random.default_rng(1).normal(0, 0.001, RATE // 2).astype(np.float32)
    stream = recogniser.create_stream()
    stream.accept_waveform(RATE, np.concatenate([room, samples.astype(np.float32), room]))
    recogniser.decode_stream(stream)
    return stream.result.text


def loudness(samples):
    count = len(samples) // FRAME
    level = np.sqrt((samples[: count * FRAME].reshape(count, FRAME) ** 2).mean(1))
    return np.convolve(level, np.ones(3) / 3, "same") / np.abs(samples).max()


def plain(text):
    text = unicodedata.normalize("NFC", text.lower()).replace("ँ", "ं")
    return "".join(SAME_SOUND.get(w, w) for w in re.findall(r"[\w\u0900-\u097f]+", text))


def likeness(text, heard):
    return difflib.SequenceMatcher(None, plain(text), plain(heard)).ratio()


def cuts(samples, lead_in_end, loudest_pause):
    """The word after each quiet moment near the end of the lead-in, and how quiet that moment is."""
    level = loudness(samples)
    begins = set()
    for quiet in range(lead_in_end - 30, min(lead_in_end + 60, len(level) - 25)):
        if level[quiet] > loudest_pause or level[quiet] > level[quiet - 4: quiet + 5].min():
            continue
        begin = quiet + int(np.argmax(level[quiet:] > max(QUIET, 2 * level[quiet])))
        if begin in begins:
            continue
        begins.add(begin)
        for end_level in (QUIET, 3 * QUIET):
            end = np.where(level > end_level)[0][-1] + 8
            word = samples[max(quiet, begin - 9) * FRAME: end * FRAME].copy()
            if len(word) < SHORTEST * RATE:
                continue
            word[:FRAME] *= np.linspace(0, 1, FRAME)
            word[-5 * FRAME:] *= np.linspace(1, 0, 5 * FRAME)
            yield word, 1 - level[quiet] / loudest_pause


def best_cut(text, sounds, word_after):
    """[word_after] is the text and sound of the word of a letter: a letter alone is hardly ever understood."""
    best = None
    # A word like "Ball" begins with voice, so before it there may be no real silence. That is tried last.
    for speed, loudest_pause in [(speed, 0.1) for speed in SPEEDS] + [(SPEEDS[0], 0.3)]:
        if best and loudest_pause > 0.1:
            break
        for lead_in, ends in lead_ins:
            for word, quiet in cuts(say(lead_in + sounds + ".", speed), ends[speed], loudest_pause):
                heard = hear(word if word_after is None else np.concatenate([word, np.zeros(RATE // 5, np.float32), word_after[1]]))
                like = likeness(text if word_after is None else text + " " + word_after[0], heard)
                if best is None or like + 0.1 * quiet > best[0]:
                    best = (like + 0.1 * quiet, like, word, heard)
            if best and best[1] == 1.0:
                return best
    return best


lead_ins = [(sounds, {speed: int(np.where(loudness(say(sounds.strip(), speed)) > QUIET)[0][-1]) for speed in SPEEDS})
            for sounds in LEAD_INS[language]]
rows = [row.rstrip("\n").split("\t") for row in open(os.path.dirname(os.path.abspath(__file__)) + "/sounds.tsv", encoding="utf8")]
rows = [(text, sounds, word) for row_language, text, sounds, word in rows if row_language == language and (not only or text in only)]
os.makedirs(f"{out_dir}/{language}", exist_ok=True)
report, made = [], {}
for text, sounds, word in sorted(rows, key=lambda row: row[2] != ""):  # words before the letters that need them
    if "!" in text:  # praise is a sentence already
        samples = say(sounds, 0.85)
        best = (1.0, likeness(text, hear(samples)), samples, hear(samples))
    else:
        best = best_cut(text, sounds, (word, made[word]) if word in made else None)
    if best is None:
        report.append((-1.0, text, "NO CUT", 0))
        continue
    made[text] = best[2]
    samples = best[2] * (0.85 / np.abs(best[2]).max())
    name = "".join(c if c.isascii() and c.isalnum() else "" if c in " !" else f"u{ord(c):04x}" for c in text.lower())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                    # Some phones swallow the first moments, and the microphone opens right after the last.
                    "-af", "adelay=100,apad=pad_dur=0.1", "-c:a", "libvorbis", "-q:a", "3", "-map_metadata", "-1", "-fflags", "+bitexact", f"{out_dir}/{language}/{name}.ogg"],
                   input=samples.astype("<f4").tobytes(), check=True)
    report.append((best[1], text, best[3], round(len(samples) / RATE, 2)))
with open(f"{out_dir}/report_{language}.tsv", "w", encoding="utf8") as file:
    for like, text, heard, seconds in sorted(report):
        file.write(f"{like:.2f}\t{text}\t{heard}\t{seconds}\n")
print(language, len(report), "sounds,", sum(r[0] == 1 for r in report), "understood exactly")
