class_name Data
## Everything the game is tuned with: guns, zombies, perk cards, unlocks, levels and scoring.

## The run: minutes to find the fuses and reach the tower, then minutes holding the roof.
const RUN_SECONDS := 15.0 * 60.0
const ROOF_SECONDS := 4.0 * 60.0
const FUSES_NEEDED := 6

## Guns. dmg per pellet, delay between shots (s), mag size, reload (s), spread (degrees, total cone), pellets,
## pierce (extra zombies a bullet goes through), range (m), knock (push), model and sound.
const WEAPONS := {
	"pistol": {"name": "Pistol", "dmg": 16.0, "delay": 0.22, "mag": 12, "reload": 1.1, "spread": 4.0, "pellets": 1,
		"pierce": 0, "range": 24.0, "knock": 0.6, "model": "Pistol", "sound": "shot_pistol", "shake": 0.10},
	"revolver": {"name": "Revolver", "dmg": 48.0, "delay": 0.48, "mag": 6, "reload": 1.6, "spread": 2.0, "pellets": 1,
		"pierce": 2, "range": 28.0, "knock": 2.0, "model": "Pistol", "sound": "shot_revolver", "shake": 0.25},
	"smg": {"name": "SMG", "dmg": 10.0, "delay": 0.075, "mag": 40, "reload": 1.5, "spread": 8.0, "pellets": 1,
		"pierce": 0, "range": 22.0, "knock": 0.35, "model": "P90", "sound": "shot_smg", "shake": 0.06},
	"shotgun": {"name": "Shotgun", "dmg": 12.0, "delay": 0.72, "mag": 6, "reload": 1.8, "spread": 26.0, "pellets": 8,
		"pierce": 0, "range": 15.0, "knock": 1.6, "model": "Shotgun", "sound": "shot_shotgun", "shake": 0.3},
	"rifle": {"name": "Rifle", "dmg": 22.0, "delay": 0.11, "mag": 30, "reload": 1.7, "spread": 3.5, "pellets": 1,
		"pierce": 1, "range": 30.0, "knock": 0.8, "model": "Rifle", "sound": "shot_rifle", "shake": 0.12},
}

## Zombies. hp, speed (m/s), dmg per hit, attack time (s), xp, size (scale), and the walk animation.
const ZOMBIES := {
	"walker": {"hp": 34.0, "speed": 1.55, "dmg": 9.0, "attack": 1.3, "xp": 1, "scale": 1.0, "walk": "Zombie_Walk_Fwd",
		"anim_speed": 1.0},
	"runner": {"hp": 26.0, "speed": 4.4, "dmg": 7.0, "attack": 1.1, "xp": 2, "scale": 0.97, "walk": "Zombie_Run_Fwd",
		"anim_speed": 1.05},
	"crawler": {"hp": 22.0, "speed": 1.0, "dmg": 8.0, "attack": 1.4, "xp": 1, "scale": 1.0, "walk": "Crawl_Fwd",
		"anim_speed": 1.2},
	"bloater": {"hp": 70.0, "speed": 1.25, "dmg": 30.0, "attack": 0.9, "xp": 5, "scale": 1.22, "walk": "Zombie_Walk_Fwd",
		"anim_speed": 0.7},
	"brute": {"hp": 260.0, "speed": 1.7, "dmg": 24.0, "attack": 1.6, "xp": 14, "scale": 1.45, "walk": "Zombie_Walk_Fwd",
		"anim_speed": 0.8},
}

## Perk cards. kind: "stat" (stacks up to max), "weapon" (swaps the gun), "now" (happens right away).
const PERKS := {
	"blood_money": {"name": "Blood Money", "text": "+30% XP from every kill.", "max": 3, "kind": "stat"},
	"leg_day": {"name": "Leg Day", "text": "Move 12% faster.", "max": 3, "kind": "stat"},
	"hit_and_run": {"name": "Hit and Run", "text": "Hurting zombies gives back stamina.", "max": 2, "kind": "stat"},
	"vampire": {"name": "Vampire", "text": "Heal 1 HP per hit. No more health pickups.", "max": 1, "kind": "stat"},
	"steady_hands": {"name": "Steady Hands", "text": "Shoot 18% faster.", "max": 3, "kind": "stat"},
	"hollow_points": {"name": "Hollow Points", "text": "+25% damage.", "max": 3, "kind": "stat"},
	"deep_mags": {"name": "Deep Mags", "text": "+50% bullets per magazine.", "max": 2, "kind": "stat"},
	"quick_hands": {"name": "Quick Hands", "text": "Reload 35% faster.", "max": 2, "kind": "stat"},
	"piercing": {"name": "Piercing Rounds", "text": "Bullets go through one more zombie.", "max": 2, "kind": "stat"},
	"second_wind": {"name": "Second Wind", "text": "Regenerate 1.5 HP a second.", "max": 3, "kind": "stat"},
	"thick_skin": {"name": "Thick Skin", "text": "+30 max HP, healed now.", "max": 3, "kind": "stat"},
	"marathon": {"name": "Marathon", "text": "+50% stamina and faster recovery.", "max": 2, "kind": "stat"},
	"scavenger": {"name": "Scavenger", "text": "Pull pickups from further away. Fuses show from further off.", "max": 2, "kind": "stat"},
	"field_medic": {"name": "Field Medic", "text": "+1 med kit, and room for one more.", "max": 2, "kind": "stat"},
	"adrenaline": {"name": "Adrenaline", "text": "Kill streaks make you faster.", "max": 1, "kind": "stat"},
	"lucky": {"name": "Lucky", "text": "+1 reroll every level.", "max": 2, "kind": "stat"},
	"firebug": {"name": "Firebug", "text": "Kills can set nearby zombies alight.", "max": 2, "kind": "stat"},
	"gear": {"name": "Spare Fuse", "text": "Get a fuse right now.", "max": 99, "kind": "now"},
	"gun_smg": {"name": "SMG", "text": "Swap your gun for a fast-firing SMG.", "max": 1, "kind": "weapon", "weapon": "smg"},
	"gun_shotgun": {"name": "Shotgun", "text": "Swap your gun for a shotgun.", "max": 1, "kind": "weapon", "weapon": "shotgun"},
	"gun_rifle": {"name": "Rifle", "text": "Swap your gun for an assault rifle.", "max": 1, "kind": "weapon", "weapon": "rifle"},
	"gun_revolver": {"name": "Revolver", "text": "Swap your gun for a heavy revolver that punches through.", "max": 1,
		"kind": "weapon", "weapon": "revolver"},
}

## Cards that start locked, opened by total score across every night.
const UNLOCKS := [
	{"id": "gun_rifle", "score": 6000},
	{"id": "firebug", "score": 12000},
	{"id": "adrenaline", "score": 20000},
	{"id": "gun_revolver", "score": 30000},
	{"id": "lucky", "score": 45000},
]

## XP needed to go from [level] to the next.
static func xp_for(level: int) -> int:
	return 10 + level * 7 + int(pow(float(level), 1.6))

## Score for a finished run.
static func score(kills: int, level: int, fuses: int, extracted: bool, seconds_left: float, streak: int) -> Dictionary:
	var base := kills * 10 + level * 100 + fuses * 250 + streak * 20
	var extraction := 5000 if extracted else 0
	var time_bonus := int(seconds_left * 8.0) if extracted else 0
	return {"base": base, "extraction": extraction, "time": time_bonus, "total": base + extraction + time_bonus}
