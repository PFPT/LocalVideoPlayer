#!/usr/bin/env python3
from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageChops, ImageDraw

SIZE = 1024
OUT = Path(__file__).resolve().parent

GRAY = (125, 135, 148, 255)
YELLOW = (245, 197, 24, 255)
AMBER = (244, 168, 24, 255)
AMBER_DEEP = (230, 132, 8, 255)
INDIGO = (92, 107, 192, 255)
INDIGO_LINE = (63, 81, 181, 255)
STRIPE = (232, 234, 246, 255)
TEAL = (38, 166, 154, 255)
TEAL_DEEP = (0, 137, 123, 255)
WHITE = (255, 255, 255, 255)
MUSTARD = (249, 168, 37, 255)
MUSTARD_DEEP = (245, 127, 23, 255)
CORAL = (255, 112, 67, 255)
CREAM = (255, 224, 178, 255)
MAGENTA = (224, 64, 251, 255)
CYAN = (0, 188, 212, 255)
VIOLET = (126, 87, 194, 255)
LILAC = (243, 229, 245, 255)
GREEN = (67, 160, 71, 255)
ORANGE = (255, 152, 0, 255)
EAR = (255, 183, 77, 255)
LENS = (69, 90, 100, 255)
BLUE_GRAY = (96, 125, 139, 255)
BLUE_GRAY_DEEP = (84, 110, 122, 255)
LIGHT_GRAY = (176, 190, 197, 255)
LENS_LIGHT = (236, 239, 241, 255)
PLAY_YELLOW = (255, 213, 79, 255)


def canvas() -> Image.Image:
    return Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))


def erase(image: Image.Image, mask: Image.Image) -> None:
    keep = ImageChops.invert(mask)
    image.putalpha(ImageChops.multiply(image.getchannel("A"), keep))


def erase_ellipse(image: Image.Image, box: tuple[int, int, int, int]) -> None:
    mask = Image.new("L", image.size, 0)
    ImageDraw.Draw(mask).ellipse(box, fill=255)
    erase(image, mask)


def erase_polygon(image: Image.Image, points: list[tuple[float, float]]) -> None:
    mask = Image.new("L", image.size, 0)
    ImageDraw.Draw(mask).polygon(points, fill=255)
    erase(image, mask)


def erase_round_rect(
    image: Image.Image,
    box: tuple[int, int, int, int],
    radius: int,
) -> None:
    mask = Image.new("L", image.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle(box, radius=radius, fill=255)
    erase(image, mask)


def play_points(cx: float, cy: float, width: float, height: float) -> list[tuple[float, float]]:
    return [
        (cx - width * 0.36, cy - height / 2),
        (cx - width * 0.36, cy + height / 2),
        (cx + width * 0.5, cy),
    ]


def circle_box(cx: float, cy: float, radius: float) -> tuple[int, int, int, int]:
    return (
        int(cx - radius),
        int(cy - radius),
        int(cx + radius),
        int(cy + radius),
    )


def draw_ring() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.ellipse((70, 70, 954, 954), fill=GRAY)
    erase_ellipse(image, (210, 210, 814, 814))
    ImageDraw.Draw(image).polygon(play_points(530, 512, 340, 380), fill=YELLOW)
    return image


def draw_reel() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.ellipse((70, 70, 954, 954), fill=AMBER)
    draw.ellipse((150, 150, 874, 874), fill=AMBER_DEEP)
    erase_ellipse(image, circle_box(390, 512, 92))
    erase_ellipse(image, circle_box(634, 512, 92))
    return image


def draw_clapper() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((150, 300, 874, 890), radius=56, fill=INDIGO)
    draw.polygon(play_points(690, 650, 200, 210), fill=PLAY_YELLOW)
    bar = canvas()
    bar_draw = ImageDraw.Draw(bar)
    bar_draw.rounded_rectangle((150, 130, 874, 360), radius=48, fill=INDIGO)
    stripes = canvas()
    stripe_draw = ImageDraw.Draw(stripes)
    for index in range(-2, 9):
        left = index * 150
        stripe_draw.polygon(
            [
                (left, 60),
                (left + 78, 60),
                (left + 300, 430),
                (left + 222, 430),
            ],
            fill=STRIPE,
        )
    mask = Image.new("L", (SIZE, SIZE), 0)
    ImageDraw.Draw(mask).rounded_rectangle((150, 130, 874, 360), radius=48, fill=255)
    stripes.putalpha(ImageChops.multiply(stripes.getchannel("A"), mask))
    image.alpha_composite(bar)
    image.alpha_composite(stripes)
    return image


def draw_tv() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((250, 760, 390, 930), radius=28, fill=TEAL_DEEP)
    draw.rounded_rectangle((634, 760, 774, 930), radius=28, fill=TEAL_DEEP)
    draw.rounded_rectangle((130, 90, 894, 760), radius=80, fill=TEAL)
    draw.polygon(play_points(530, 420, 300, 320), fill=WHITE)
    return image


def draw_filmstrip() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((40, 300, 984, 724), radius=40, fill=MUSTARD)
    draw.rounded_rectangle((40, 392, 984, 632), radius=8, fill=MUSTARD_DEEP)
    for index in range(8):
        left = 78 + index * 114
        erase_round_rect(image, (left, 328, left + 58, 386), 10)
        erase_round_rect(image, (left, 638, left + 58, 696), 10)
    return image


def draw_open_clapper() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((150, 430, 900, 920), radius=52, fill=CORAL)
    stick = canvas()
    stick_draw = ImageDraw.Draw(stick)
    stick_draw.rounded_rectangle((210, 300, 930, 470), radius=48, fill=CREAM)
    stick_draw.ellipse((130, 280, 330, 490), fill=CREAM)
    image.alpha_composite(stick.rotate(26, center=(230, 390), resample=Image.Resampling.BICUBIC))
    return image


def draw_duo() -> Image.Image:
    image = canvas()

    def donut(cx: float, cy: float, color: tuple[int, int, int, int]) -> Image.Image:
        layer = canvas()
        ImageDraw.Draw(layer).ellipse(circle_box(cx, cy, 300), fill=color)
        erase_ellipse(layer, circle_box(cx, cy, 168))
        return layer

    image.alpha_composite(donut(390, 512, MAGENTA))
    image.alpha_composite(donut(634, 512, CYAN))
    return image


def draw_letter() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((140, 140, 884, 884), radius=150, fill=VIOLET)
    draw.rounded_rectangle((300, 270, 455, 754), radius=36, fill=LILAC)
    draw.rounded_rectangle((300, 600, 740, 754), radius=36, fill=LILAC)
    return image


def draw_green_play() -> Image.Image:
    image = canvas()
    ImageDraw.Draw(image).ellipse((70, 70, 954, 954), fill=GREEN)
    erase_polygon(image, play_points(545, 512, 390, 430))
    return image


def draw_cat() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.polygon([(230, 250), (150, 40), (430, 230)], fill=ORANGE)
    draw.polygon([(794, 250), (874, 40), (594, 230)], fill=ORANGE)
    draw.polygon([(250, 230), (190, 90), (390, 220)], fill=EAR)
    draw.polygon([(774, 230), (834, 90), (634, 220)], fill=EAR)
    draw.ellipse((145, 210, 879, 944), fill=ORANGE)
    draw.ellipse(circle_box(390, 540, 92), fill=LENS)
    draw.ellipse(circle_box(390, 540, 58), fill=LENS_LIGHT)
    draw.ellipse(circle_box(390, 540, 28), fill=LENS)
    draw.ellipse(circle_box(650, 545, 48), fill=LENS)
    draw.ellipse(circle_box(512, 690, 28), fill=CORAL)
    return image


def draw_outline_camera() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((130, 250, 894, 860), radius=90, outline=INDIGO_LINE, width=72)
    draw.rounded_rectangle((400, 145, 624, 310), radius=40, fill=INDIGO_LINE)
    draw.ellipse(circle_box(512, 590, 175), outline=INDIGO_LINE, width=64)
    return image


def draw_simple_camera() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((400, 170, 640, 330), radius=36, fill=BLUE_GRAY_DEEP)
    draw.rounded_rectangle((130, 280, 894, 870), radius=96, fill=BLUE_GRAY)
    draw.ellipse(circle_box(512, 590, 190), fill=LENS_LIGHT)
    draw.ellipse(circle_box(512, 590, 120), fill=BLUE_GRAY_DEEP)
    draw.ellipse(circle_box(450, 530, 28), fill=WHITE)
    return image


def draw_accent_camera() -> Image.Image:
    image = canvas()
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((400, 180, 630, 330), radius=32, fill=LIGHT_GRAY)
    draw.rounded_rectangle((140, 290, 884, 860), radius=96, fill=LIGHT_GRAY)
    draw.ellipse(circle_box(470, 590, 175), fill=BLUE_GRAY)
    draw.ellipse(circle_box(470, 590, 100), fill=BLUE_GRAY_DEEP)
    draw.ellipse(circle_box(730, 450, 52), fill=CORAL)
    return image


def main() -> None:
    drawings = [
        ("01_default.png", draw_ring),
        ("02.png", draw_reel),
        ("03.png", draw_clapper),
        ("04.png", draw_tv),
        ("05.png", draw_filmstrip),
        ("06.png", draw_open_clapper),
        ("07.png", draw_duo),
        ("08.png", draw_letter),
        ("09.png", draw_green_play),
        ("10.png", draw_cat),
        ("11.png", draw_outline_camera),
        ("12.png", draw_simple_camera),
        ("13.png", draw_accent_camera),
    ]
    for name, draw in drawings:
        image = draw()
        if image.getchannel("A").getbbox() is None:
            raise SystemExit(f"Empty source: {name}")
        path = OUT / name
        image.save(path)
        print(f"wrote {path.name}")


if __name__ == "__main__":
    main()
