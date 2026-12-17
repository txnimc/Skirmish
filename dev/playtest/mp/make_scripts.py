# Writes dev/playtest/mp/alfa.txt and bravo.txt (run: python dev/playtest/mp/make_scripts.py dev/playtest/mp).
# writes dev/playtest/mp/alfa.txt and bravo.txt: two clients on one dedicated server, kept in step by the "step"
# scoreboard (S: the scene Alfa started; A/B: 10*scene+1 ready, 10*scene+2 done)
import sys
from pathlib import Path
out = Path(sys.argv[1])
A, B = [], []
def both(*lines):
    A.extend(lines); B.extend(lines)
setup = """cmd gamemode survival @a
cmd difficulty normal
cmd time set 6000
cmd weather clear
cmd gamerule advance_time false
cmd gamerule spawn_mobs false
cmd effect clear @a
cmd effect give @a minecraft:resistance infinite 2 true
cmd effect give @a minecraft:saturation infinite 4 true
cmd effect give @a minecraft:regeneration infinite 1 true
cmd effect give @a minecraft:night_vision infinite 0 true""".split("\n")
A += ["# Alfa: the leader, no added latency", "fail-fast off", "await 3600 mp_player Bravo", "await 1200 mp_step S 0"] + setup
B += ["# Bravo: joins through the latency proxy", "await 3600 mp_player Alfa", "await 1200 mp_step S 0"]
both("camera first", "hud on")
# the server's ping estimate climbs slowly after a join (an average over keep-alives 15 s apart): wait until it is most
# of Bravo's real ping (mp.py sets the score P), so Parry Lag Grace and Lag Compensation work with what they will have
A += ["await 4800 mp_ping Bravo P"]

scene = 0
def start(title, setup_a=(), ready_b=()):
    """Alfa sets up and starts the scene; Bravo waits for it, resets, says ready."""
    global scene
    scene += 1
    n = scene
    A.extend([f"# scene {n}: {title}", "cmd item replace entity @a weapon.mainhand with minecraft:iron_sword",
              "cmd item replace entity @a weapon.offhand with minecraft:air",
              "cmd tp Alfa 0.5 -60 0.5 -90 0", "cmd tp Bravo 2.9 -60 0.5 90 0",
              "cmd kill @e[type=!minecraft:player]", *setup_a, "wait 30",
              "look -90 0", "java mp_seen reset", "java mp_hurt reset", "java mp_move reset",
              f"cmd scoreboard players set S step {n}", f"await 600 mp_step B {10 * n + 1}"])
    B.extend([f"# scene {n}: {title}", f"await 6000 mp_step S {n}", "look 90 0", "java mp_seen reset", "java mp_hurt reset",
              "java mp_move reset", *ready_b, f"cmd scoreboard players set B step {10 * n + 1}"])
    return n
def done(n, a_checks=(), b_checks=()):
    B.extend([*b_checks, f"cmd scoreboard players set B step {10 * n + 2}"])
    A.extend([f"await 600 mp_step B {10 * n + 2}", *a_checks])

# 1: Alfa hits Bravo
n = start("Alfa's swing lands on Bravo")
A += ["java swing 90", "wait 40", "java mp_seen self RELEASE"]
B += ["await 100 mp_seen Alfa WINDUP", "wait 4", "shot b_sees_alfa_swing", "wait 40", "java mp_phase Alfa"]
done(n, ["shot a_after_hit"], ["java mp_hurt yes", "java mp_seen Alfa RELEASE", "java splats 1"])

# 2: Bravo (lagged) hits Alfa
n = start("Bravo's swing lands on Alfa")
A += ["await 100 mp_seen Bravo WINDUP", "wait 4", "shot a_sees_bravo_swing", "wait 40"]
B += ["java swing 270", "wait 40", "java mp_seen self RELEASE"]
done(n, ["java mp_hurt yes", "java mp_seen Bravo RELEASE", "java splats 1"], [])

# 3: Bravo parries Alfa the moment the wind-up shows (at 300 ms ping only in time thanks to Parry Lag Grace)
n = start("Bravo parries Alfa")
A += ["java swing 90", "wait 50"]
B += ["await 100 mp_seen Alfa WINDUP", "press key.use", "wait 3", "shot b_parries", "wait 47"]
done(n, ["java mp_seen self STAGGER", "java mp_seen Bravo PARRY"], ["java mp_hurt no", "java mp_seen self PARRY", "java mp_seen Alfa STAGGER"])

# 4: Alfa parries Bravo
n = start("Alfa parries Bravo")
A += ["await 100 mp_seen Bravo WINDUP", "press key.use", "wait 3", "shot a_parries", "wait 47"]
B += ["java swing 270", "wait 50"]
done(n, ["java mp_hurt no", "java mp_seen self PARRY", "java mp_seen Bravo STAGGER"], ["java mp_seen self STAGGER"])

# 5: Bravo chambers Alfa (answers the same swing, started later)
n = start("Bravo chambers Alfa")
A += ["java swing 90", "wait 50"]
B += ["await 100 mp_seen Alfa WINDUP", "java swing 90", "wait 50"]
done(n, ["java mp_seen self STAGGER", "java mp_hurt yes"], ["java mp_hurt no", "java mp_seen Alfa STAGGER"])

# 6: Bravo raises a shield, Alfa swings into it; then Bravo bashes
n = start("Bravo's shield", ["cmd item replace entity Bravo weapon.offhand with minecraft:shield"])
B += ["hold key.use 100", "wait 70", "press key.skirmish.kick", "wait 4", "shot b_bash", "wait 30"]
A += ["await 40 mp_move Bravo using", "wait 6", "shot a_sees_bravo_shield", "java swing 90", "wait 50", "await 40 mp_move Bravo bash", "shot a_sees_bash"]
done(n, ["java mp_move Bravo using"], ["java mp_hurt no"])

# 7: Alfa kicks Bravo
n = start("Alfa kicks Bravo")
A += ["press key.skirmish.kick", "wait 40"]
B += ["await 60 mp_move Alfa kick", "shot b_sees_kick", "wait 30"]
done(n, [], ["java mp_move Alfa kick"])

# 8: Alfa throws at Bravo: the sword sticks in Bravo on both screens
n = start("Alfa's throw sticks in Bravo", ["cmd gamerule keep_inventory true"])
A += ["press key.skirmish.throw", "await 30 mp_move self hurl", "wait 40"]
B += ["await 60 mp_move Alfa hurl", "shot b_sees_wind_up", "wait 40", "camera front", "wait 3", "shot b_body", "camera first"]
done(n, ["java mp_body Bravo 1", "camera back", "look -90 10", "wait 3", "shot a_sees_body", "camera first"], ["java mp_body self 1"])

# 9: chopping, marks and gashes reach the other client
n = start("Alfa chops a log", ["cmd fill 3 -60 3 3 -57 3 minecraft:oak_log", "cmd tp Alfa 0.5 -60 3.5 -90 0", "cmd tp Bravo 0.5 -60 6.5 180 0",
                               "cmd item replace entity Alfa weapon.mainhand with minecraft:iron_axe"])
A += ["look -90 0", "wait 2", "java swing 90", "wait 50"]
B += ["look 210 15", "wait 60", "shot b_sees_chop"]
done(n, ["java gash 3 -59 3 1 1"], ["java gash 3 -59 3 1 1", "java marks 0"])

# 10: Bravo turns while swinging: Alfa sees the head turn smoothly, both agree where it ends
n = start("Bravo turns through a swing", [], [])
A += ["java mp_track Bravo", "wait 60", "java mp_track report 4"]
B += ["java swing 90"] + ["java turn 6 any", "wait 1"] * 14 + ["wait 30", "cmd execute store result score Byaw step run data get entity @s Rotation[0]"]
done(n, ["java mp_yaw_score Bravo Byaw 3"], ["await 40 mp_yaw_score self Byaw 3"])

# 11: Bravo parries only after the blow landed on his screen: Parry Lag Grace must not save that one
n = start("Bravo parries too late")
A += ["java swing 90", "wait 50"]
B += ["await 100 mp_hurt yes", "press key.use", "wait 50"]
done(n, ["java mp_seen self STAGGER no"], ["java mp_hurt yes", "java mp_seen self PARRY", "java mp_seen Alfa STAGGER no"])

A += ["cmd scoreboard players set S step 99", "await 600 mp_step B 992", "shot a_end"]
B += ["await 1200 mp_step S 99", f"cmd scoreboard players set B step 992", "shot b_end"]
out.mkdir(parents=True, exist_ok=True)
(out / "alfa.txt").write_text("\n".join(A) + "\n", encoding="utf-8")
(out / "bravo.txt").write_text("\n".join(B) + "\n", encoding="utf-8")
print(len(A), len(B))
