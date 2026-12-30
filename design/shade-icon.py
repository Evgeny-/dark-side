"""Prints the paths of ic_tile.xml and ic_app_mono.xml: the dark side of the moon, on a 24 x 24 grid."""
import math


def crescent(R, cx, cy, r, ox, oy):
    """The part of circle (cx, cy, R) that lies outside circle (ox, oy, r)."""
    d = math.hypot(ox - cx, oy - cy)
    a = (R * R - r * r + d * d) / (2 * d)
    h = math.sqrt(R * R - a * a)
    ux, uy = (ox - cx) / d, (oy - cy) / d
    p = cx + a * ux - h * uy, cy + a * uy + h * ux
    q = cx + a * ux + h * uy, cy + a * uy - h * ux
    return (f"M{p[0]:.2f},{p[1]:.2f}A{R},{R} 0,1 1,{q[0]:.2f},{q[1]:.2f}"
            f"A{r},{r} 0,{int(a < d)} 0,{p[0]:.2f},{p[1]:.2f}z")


def disc(x, y, r):
    return f"M{x - r:.2f},{y}a{r},{r} 0,1 0,{2 * r:.2f} 0a{r},{r} 0,1 0,{-2 * r:.2f} 0z"


print(disc(12, 12, 9.6) + disc(12, 12, 8.5))    # the thin ring
print(crescent(9.6, 12, 12, 8.4, 9.3, 14.2))    # the lit edge
print(disc(8.2, 11, 1.5))                       # three craters
print(disc(11.6, 16.2, 1.9))
print(disc(6.9, 15.6, 0.9))
