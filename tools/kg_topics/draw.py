"""Our own pictures for the KG topics, where no emoji says it plainly: draw(topic, word) gives a 512 px picture."""
from PIL import Image, ImageDraw

SIZE, FINE = 512, 4  # drawn four times larger, so that edges are smooth
INK, EDGE = "#1B2559", "#C4CEEC"
COLOURS = {"Red": "#E53935", "Blue": "#1E66E5", "Yellow": "#FFD21F", "Green": "#2E9E44", "Orange": "#FB8C00", "Pink": "#F472B6",
           "Purple": "#8E44AD", "Brown": "#7B4A21", "Black": "#111111", "White": "#FFFFFF"}
DAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]


def scaled(points):
    return [(x * FINE, y * FINE) for x, y in points]


def draw(topic, word):
    image = Image.new("RGBA", (SIZE * FINE, SIZE * FINE))
    pen = ImageDraw.Draw(image)
    line = 10 * FINE

    def box(x0, y0, x1, y1):
        return [x0 * FINE, y0 * FINE, x1 * FINE, y1 * FINE]

    if topic == "colours":  # a splash of paint
        for x, y, r in ((256, 256, 170), (120, 170, 62), (395, 150, 70), (410, 350, 60), (140, 385, 66), (262, 80, 46), (262, 440, 44)):
            if word == "White":
                pen.ellipse(box(x - r - 9, y - r - 9, x + r + 9, y + r + 9), fill=EDGE)
        for x, y, r in ((256, 256, 170), (120, 170, 62), (395, 150, 70), (410, 350, 60), (140, 385, 66), (262, 80, 46), (262, 440, 44)):
            pen.ellipse(box(x - r, y - r, x + r, y + r), fill=COLOURS[word])
    elif topic == "shapes":
        blue = "#1E66E5"
        if word == "Circle":
            pen.ellipse(box(66, 66, 446, 446), fill=blue)
        elif word == "Oval":
            pen.ellipse(box(36, 126, 476, 386), fill="#F472B6")
        elif word == "Square":
            pen.rectangle(box(86, 86, 426, 426), fill="#E53935")
        elif word == "Rectangle":
            pen.rectangle(box(36, 136, 476, 376), fill="#2E9E44")
        elif word == "Triangle":
            pen.polygon(scaled([(256, 60), (470, 430), (42, 430)]), fill="#FB8C00")
        elif word == "Diamond":
            pen.polygon(scaled([(256, 36), (430, 256), (256, 476), (82, 256)]), fill="#8E44AD")
        elif word == "Star":
            from math import cos, pi, sin
            pen.polygon(scaled([(256 + r * sin(k * pi / 5), 270 - r * cos(k * pi / 5)) for k in range(10) for r in [225 if k % 2 == 0 else 92]]), fill="#FFB822")
        elif word == "Heart":
            pen.ellipse(box(50, 80, 270, 300), fill="#E53935")
            pen.ellipse(box(242, 80, 462, 300), fill="#E53935")
            pen.polygon(scaled([(74, 260), (438, 260), (256, 462)]), fill="#E53935")
            pen.polygon(scaled([(160, 180), (256, 215), (352, 180), (440, 262), (72, 262)]), fill="#E53935")
    elif topic == "days":  # a week of seven boxes, and the one that is meant
        day = DAYS.index(word)
        pen.rounded_rectangle(box(36, 96, 476, 436), 44 * FINE, fill="#FFFFFF", outline=EDGE, width=line)
        pen.rounded_rectangle(box(36, 96, 476, 186), 44 * FINE, fill="#E53935")
        pen.rectangle(box(36, 146, 476, 186), fill="#E53935")
        for x in (146, 366):
            pen.rounded_rectangle(box(x - 14, 56, x + 14, 136), 14 * FINE, fill=INK)
        for k in range(7):
            row, column = divmod(k, 4)
            x, y = 110 + column * 97 + (48 if row else 0), 256 + row * 100
            r = 42 if k == day else 26
            pen.ellipse(box(x - r, y - r, x + r, y + r), fill="#FFB822" if k == day else EDGE)
    elif topic == "opposites" and word in ("Up", "Down"):
        points = [(256, 40), (446, 250), (326, 250), (326, 470), (186, 470), (186, 250), (66, 250)]
        pen.polygon(scaled(points if word == "Up" else [(x, SIZE - y) for x, y in points]), fill="#2E9E44" if word == "Up" else "#1E66E5")
    else:
        raise ValueError(f"no drawing for {topic} {word}")
    return image.resize((SIZE, SIZE), Image.LANCZOS)


def big_and_small(elephant, word):
    """Both sizes are shown, and the one that is meant is in full colour."""
    image = Image.new("RGBA", (SIZE, SIZE))
    pale = elephant.copy()
    pale.putalpha(elephant.getchannel("A").point(lambda a: a * 30 // 100))
    big, small = (elephant, pale) if word == "Big" else (pale, elephant)
    large = big.resize((370, 370), Image.LANCZOS)
    image.alpha_composite(large, (0, 70))
    little = small.resize((140, 140), Image.LANCZOS)
    image.alpha_composite(little, (368, 292))
    return image
