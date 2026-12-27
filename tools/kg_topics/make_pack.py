"""Puts the KG topics together: make_pack.py NOTO_PNG_DIR SOUNDS_DIR PACK_DIR

Writes bolbuddy-kg-topics.zip to PACK_DIR, for a GitHub release, and the topics in STARTER with the sounds of the letters
and numbers into the app. NOTO_PNG_DIR has the 512 px pictures of Noto Emoji v2.042 (Apache 2.0) as CODE.png; use no
newer version, its licence is not clear. SOUNDS_DIR has en/ and hi/ from ../kg_voice/make_sounds.py.

Needs: pip install pillow.
"""
import hashlib, os, shutil, sys, zipfile
from PIL import Image
from draw import big_and_small, draw

STARTER = ["fruits", "vehicles", "animals"]
HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = HERE + "/../../app/src/main/assets"
noto_dir, sounds_dir, pack_dir = sys.argv[1:4]
LIST = "topics.tsv"


def sound_name(text):  # as RecordedWordsEngine.fileName
    return "".join(c if c.isascii() and c.isalnum() else "" if c in " .!" else f"u{ord(c):04x}" for c in text.lower()) + ".ogg"


def picture(topic, word, code):
    if code != "draw":
        return code, Image.open(f"{noto_dir}/{code}.png").convert("RGBA")
    name = f"{topic}_{word.lower()}"
    if word in ("Big", "Small"):
        return name, big_and_small(Image.open(noto_dir + "/1f418.png").convert("RGBA"), word)
    return name, draw(topic, word)


def write(rows, folder, sounds_folder):
    for sub in (folder + "/pictures", sounds_folder + "/en", sounds_folder + "/hi"):
        os.makedirs(sub, exist_ok=True)
    lines = []
    for topic, english, hindi, code in rows:
        if code:
            code, image = picture(topic, english, code)
            image.save(f"{folder}/pictures/{code}.webp", quality=82)
            for language, word in (("en", english), ("hi", hindi)):
                shutil.copyfile(f"{sounds_dir}/{language}/{sound_name(word)}", f"{sounds_folder}/{language}/{sound_name(word)}")
        lines.append("\t".join((topic, english, hindi, code)) + "\n")
    with open(f"{folder}/{LIST}", "w", encoding="utf8", newline="\n") as file:
        file.writelines(lines)


rows = [line.rstrip("\n").split("\t") for line in open(HERE + "/words.tsv", encoding="utf8") if not line.startswith("#")]
for old in (pack_dir + "/files", ASSETS + "/kg_topics", ASSETS + "/kg_words"):
    shutil.rmtree(old, ignore_errors=True)
write(rows, pack_dir + "/files", pack_dir + "/files")
for name in ("LICENSE-APACHE-2.0.txt", "NOTICE.txt"):  # the licence asks for a copy with the files
    with open(f"{HERE}/{name}", encoding="utf8") as text, open(f"{pack_dir}/files/{name}", "w", encoding="utf8", newline="\n") as copy:
        copy.write(text.read())
write([row for row in rows if row[0] in STARTER], ASSETS + "/kg_topics", ASSETS + "/kg_words")
# The letters with their words, the numbers and the praise are always in the app.
for line in open(HERE + "/../kg_voice/app_words.tsv", encoding="utf8"):
    language, text = line.rstrip("\n").split("\t")
    shutil.copyfile(f"{sounds_dir}/{language}/{sound_name(text)}", f"{ASSETS}/kg_words/{language}/{sound_name(text)}")

archive = pack_dir + "/bolbuddy-kg-topics.zip"
with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as pack:
    for folder, _, names in sorted(os.walk(pack_dir + "/files")):
        for name in sorted(names):
            path = os.path.join(folder, name)
            # The same files always give the same archive, so that its SHA-256 can be checked.
            entry = zipfile.ZipInfo(os.path.relpath(path, pack_dir + "/files").replace(os.sep, "/"), (2026, 1, 1, 0, 0, 0))
            pack.writestr(entry, open(path, "rb").read())
print("sizeBytes", os.path.getsize(archive), "sha256", hashlib.sha256(open(archive, "rb").read()).hexdigest())
