class_name Data
extends RefCounted
## The numbers behind the game: weapons, shields, armour and every kind of enemy, with their attacks.
##
## An attack: "anim" (the KayKit animation), "speed" (how fast it plays), "hits" (windows, in the animation's own
## seconds, when the blade does damage), "cancel" (animation seconds after which the next attack or a dodge can cut it
## short), "lunge" (metres stepped forward while it winds up and swings), "dmg" and "poise" (damage, and how much it
## shakes the target's footing), "stamina" (cost). Enemy attacks add "range" [min, max] metres, "weight" (how often it's
## chosen), "windup" (animation seconds of the telegraph: played slower, the blade glints at its end), "track" (how
## long it keeps turning towards you) and "cooldown".

const WEAPONS := {
	"longsword": {
		"name": "Longsword", "model": "sword_1handed", "hands": 1, "kind": "sword",
		"about": "A knight's straight sword. Quick, steady, and kind to the dexterous.",
		"scale_str": 0.4, "scale_dex": 1.0,
		"light": [
			{"anim": "1H_Melee_Attack_Slice_Diagonal", "speed": 1.3, "hits": [[0.30, 0.48]], "cancel": 0.56, "lunge": 0.7, "dmg": 42.0, "poise": 11.0, "stamina": 15.0},
			{"anim": "1H_Melee_Attack_Slice_Horizontal", "speed": 1.25, "hits": [[0.16, 0.33]], "cancel": 0.46, "lunge": 0.6, "dmg": 44.0, "poise": 11.0, "stamina": 15.0},
			{"anim": "1H_Melee_Attack_Chop", "speed": 1.3, "hits": [[0.49, 0.65]], "cancel": 0.78, "lunge": 0.8, "dmg": 52.0, "poise": 16.0, "stamina": 17.0},
		],
		"heavy": [{"anim": "1H_Melee_Attack_Stab", "speed": 1.15, "hits": [[0.32, 0.46]], "cancel": 0.78, "lunge": 1.6, "dmg": 74.0, "poise": 26.0, "stamina": 25.0}],
		"crit": {"anim": "1H_Melee_Attack_Stab", "speed": 1.0, "hits": [[0.32, 0.46]], "cancel": 1.2, "lunge": 0.3, "dmg": 150.0, "poise": 99.0, "stamina": 0.0},
	},
	"greatsword": {
		"name": "Greatsword", "model": "sword_2handed", "hands": 2, "kind": "sword",
		"about": "A two-handed blade taller than a man. Slow and terrible: every swing staggers.",
		"scale_str": 1.1, "scale_dex": 0.3,
		"light": [
			{"anim": "2H_Melee_Attack_Slice", "speed": 1.0, "hits": [[0.32, 0.46]], "cancel": 0.64, "lunge": 0.8, "dmg": 82.0, "poise": 30.0, "stamina": 26.0},
			{"anim": "2H_Melee_Attack_Chop", "speed": 1.15, "hits": [[0.60, 0.88]], "cancel": 1.02, "lunge": 0.9, "dmg": 96.0, "poise": 38.0, "stamina": 28.0},
		],
		"heavy": [{"anim": "2H_Melee_Attack_Spin", "speed": 1.2, "hits": [[0.57, 1.40]], "multi": true, "cancel": 1.62, "lunge": 1.2, "dmg": 74.0, "poise": 30.0, "stamina": 40.0}],
		"crit": {"anim": "2H_Melee_Attack_Stab", "speed": 1.0, "hits": [[0.32, 0.46]], "cancel": 1.2, "lunge": 0.3, "dmg": 230.0, "poise": 99.0, "stamina": 0.0},
	},
	"axe": {
		"name": "Bearded Axe", "model": "axe_1handed", "hands": 1, "kind": "axe",
		"about": "A woodsman's axe turned to war. Heavy blows that break guards.",
		"scale_str": 0.9, "scale_dex": 0.5,
		"light": [
			{"anim": "1H_Melee_Attack_Chop", "speed": 1.2, "hits": [[0.49, 0.65]], "cancel": 0.78, "lunge": 0.7, "dmg": 58.0, "poise": 20.0, "stamina": 19.0},
			{"anim": "1H_Melee_Attack_Slice_Horizontal", "speed": 1.15, "hits": [[0.16, 0.33]], "cancel": 0.48, "lunge": 0.6, "dmg": 54.0, "poise": 18.0, "stamina": 19.0},
		],
		"heavy": [{"anim": "2H_Melee_Attack_Chop", "speed": 1.3, "hits": [[0.60, 0.88]], "cancel": 1.05, "lunge": 1.0, "dmg": 92.0, "poise": 40.0, "stamina": 30.0}],
		"crit": {"anim": "1H_Melee_Attack_Stab", "speed": 1.0, "hits": [[0.32, 0.46]], "cancel": 1.2, "lunge": 0.3, "dmg": 175.0, "poise": 99.0, "stamina": 0.0},
	},
}

## Shields: how much of a blow they stop, how well they hold (less stamina lost blocking), and how forgiving a parry is.
const SHIELDS := {
	"round": {"name": "Round Shield", "model": "shield_round", "block": 0.85, "stability": 0.55, "parry": 0.22, "about": "A light shield, easy to parry with."},
	"heater": {"name": "Heater Shield", "model": "shield_square", "block": 1.0, "stability": 0.68, "parry": 0.16, "about": "Stops a blow whole. Harder to parry with."},
	"spiked": {"name": "Spiked Shield", "model": "shield_spikes", "block": 0.75, "stability": 0.45, "parry": 0.27, "about": "Made for parrying: the widest window of any shield."},
}
## A two-handed weapon blocks with its blade.
const BLADE_GUARD := {"name": "Blade guard", "block": 0.7, "stability": 0.5, "parry": 0.15}

const ARMOR := {
	"knight": {"name": "Knight's Plate", "model": "Knight", "defense": 0.2, "regen": 1.0, "roll": 1.0, "about": "Full plate. Takes blows well; rolls like a knight."},
	"barbarian": {"name": "Raider's Leathers", "model": "Barbarian", "defense": 0.1, "regen": 1.15, "roll": 1.08, "about": "Light leathers. Stamina returns quicker; rolls quicker."},
	"rogue": {"name": "Hooded Garb", "model": "Rogue_Hooded", "defense": 0.05, "regen": 1.3, "roll": 1.15, "about": "Cloth and a hood. The quickest on your feet, the softest to hit."},
}

const ENEMIES := {
	"thrall": {
		"name": "Hollow Thrall", "model": "Skeleton_Minion", "scale": 0.82, "hp": 120.0, "poise": 24.0, "embers": 45,
		"walk": 1.6, "run": 4.4, "sight": 15.0, "radius": 0.42, "height": 1.8, "weapon": "Skeleton_Blade",
		"dodge": 0.22, "block": 0.0, "aggro": 0.9, "sound": "skel",
		"attacks": [
			{"anim": "1H_Melee_Attack_Slice_Diagonal", "speed": 1.1, "windup": 0.26, "hits": [[0.30, 0.48]], "cancel": 0.8, "lunge": 0.8, "dmg": 38.0, "poise": 14.0, "range": [0.0, 2.3], "weight": 3.0, "track": 0.26, "cooldown": 0.5},
			{"anim": "Dualwield_Melee_Attack_Slice", "speed": 1.05, "windup": 0.45, "hits": [[0.50, 0.62], [0.68, 0.82]], "cancel": 1.0, "lunge": 1.0, "dmg": 30.0, "poise": 10.0, "range": [0.0, 2.5], "weight": 2.0, "track": 0.42, "cooldown": 0.9},
			{"anim": "1H_Melee_Attack_Stab", "speed": 1.05, "windup": 0.3, "hits": [[0.32, 0.45]], "cancel": 0.9, "lunge": 2.6, "dmg": 46.0, "poise": 18.0, "range": [2.2, 5.0], "weight": 2.0, "track": 0.3, "cooldown": 1.2},
		],
	},
	"knight": {
		"name": "Grave Knight", "model": "Skeleton_Warrior", "scale": 0.86, "hp": 260.0, "poise": 46.0, "embers": 95,
		"walk": 1.5, "run": 3.5, "sight": 16.0, "radius": 0.45, "height": 1.95, "weapon": "Skeleton_Blade",
		"shield": "Skeleton_Shield_Small_A", "dodge": 0.05, "block": 0.55, "aggro": 0.6, "sound": "skel",
		"attacks": [
			{"anim": "1H_Melee_Attack_Chop", "speed": 1.0, "windup": 0.45, "hits": [[0.49, 0.65]], "cancel": 0.95, "lunge": 0.7, "dmg": 58.0, "poise": 22.0, "range": [0.0, 2.4], "weight": 3.0, "track": 0.42, "cooldown": 0.8},
			{"anim": "1H_Melee_Attack_Slice_Horizontal", "speed": 0.95, "windup": 0.14, "hits": [[0.16, 0.33]], "cancel": 0.7, "lunge": 0.6, "dmg": 48.0, "poise": 18.0, "range": [0.0, 2.3], "weight": 2.0, "track": 0.14, "cooldown": 0.7},
			{"anim": "1H_Melee_Attack_Jump_Chop", "speed": 1.0, "windup": 0.55, "hits": [[0.62, 0.78]], "cancel": 1.2, "lunge": 4.5, "dmg": 72.0, "poise": 30.0, "range": [3.5, 8.0], "weight": 2.0, "track": 0.55, "cooldown": 2.5, "shock": 2.2},
			{"anim": "Block_Attack", "speed": 1.1, "windup": 0.25, "hits": [[0.28, 0.45]], "cancel": 0.8, "lunge": 0.5, "dmg": 22.0, "poise": 35.0, "range": [0.0, 1.8], "weight": 1.0, "track": 0.25, "cooldown": 1.5},
		],
	},
	"archer": {
		"name": "Bone Archer", "model": "Skeleton_Rogue", "scale": 0.82, "hp": 95.0, "poise": 18.0, "embers": 60,
		"walk": 1.5, "run": 3.6, "sight": 22.0, "radius": 0.42, "height": 1.8, "weapon": "Skeleton_Crossbow",
		"dodge": 0.35, "block": 0.0, "aggro": 0.3, "sound": "skel", "ranged": true, "keep": [7.0, 15.0],
		"attacks": [
			{"anim": "1H_Ranged_Shoot", "speed": 1.0, "aim": 1.0, "windup": 0.08, "hits": [], "bolt": 0.1, "cancel": 0.7, "lunge": 0.0, "dmg": 42.0, "poise": 14.0, "range": [4.0, 24.0], "weight": 4.0, "track": 0.1, "cooldown": 1.4},
			{"anim": "Unarmed_Melee_Attack_Kick", "speed": 1.1, "windup": 0.28, "hits": [[0.28, 0.40]], "cancel": 0.75, "lunge": 0.4, "dmg": 24.0, "poise": 26.0, "range": [0.0, 2.0], "weight": 2.0, "track": 0.28, "cooldown": 1.0},
		],
	},
	"brute": {
		"name": "Barrow Brute", "model": "Skeleton_Warrior", "scale": 1.3, "hp": 560.0, "poise": 95.0, "embers": 190,
		"walk": 1.3, "run": 2.9, "sight": 14.0, "radius": 0.7, "height": 2.9, "weapon": "Skeleton_Axe",
		"dodge": 0.0, "block": 0.0, "aggro": 0.7, "sound": "brute", "tint": Color(0.55, 0.5, 0.48), "armor": 0.15, "hyper": true,
		"attacks": [
			{"anim": "2H_Melee_Attack_Chop", "speed": 0.9, "windup": 0.6, "hits": [[0.60, 0.88]], "cancel": 1.3, "lunge": 0.8, "dmg": 98.0, "poise": 45.0, "range": [0.0, 3.2], "weight": 3.0, "track": 0.6, "cooldown": 1.2, "shock": 2.4},
			{"anim": "2H_Melee_Attack_Slice", "speed": 0.85, "windup": 0.32, "hits": [[0.32, 0.46]], "cancel": 0.9, "lunge": 0.7, "dmg": 82.0, "poise": 40.0, "range": [0.0, 3.3], "weight": 3.0, "track": 0.32, "cooldown": 1.0},
			{"anim": "2H_Melee_Attack_Spin", "speed": 0.95, "windup": 0.56, "hits": [[0.57, 1.40]], "multi": true, "cancel": 1.9, "lunge": 1.4, "dmg": 60.0, "poise": 30.0, "range": [0.0, 3.4], "weight": 1.5, "track": 0.5, "cooldown": 3.0},
		],
	},
	"warden": {
		"name": "The Hollow Warden", "model": "Skeleton_Warrior", "scale": 2.3, "hp": 2800.0, "poise": 320.0, "embers": 3200,
		"walk": 1.6, "run": 4.2, "sight": 40.0, "radius": 1.15, "height": 5.0, "weapon": "Skeleton_Axe",
		"shield": "", "dodge": 0.0, "block": 0.0, "aggro": 1.0, "sound": "boss", "tint": Color(0.62, 0.58, 0.56), "armor": 0.1, "hyper": true, "boss": true,
		"attacks": [
			{"id": "sweep", "anim": "2H_Melee_Attack_Slice", "speed": 0.78, "windup": 0.32, "hits": [[0.32, 0.47]], "cancel": 0.95, "lunge": 1.4, "dmg": 92.0, "poise": 50.0, "range": [0.0, 6.0], "weight": 3.0, "track": 0.32, "cooldown": 0.6},
			{"id": "slam", "anim": "2H_Melee_Attack_Chop", "speed": 0.8, "windup": 0.6, "hits": [[0.62, 0.88]], "cancel": 1.3, "lunge": 1.0, "dmg": 128.0, "poise": 70.0, "range": [0.0, 6.2], "weight": 3.0, "track": 0.62, "cooldown": 0.9, "shock": 4.6},
			{"id": "leap", "anim": "1H_Melee_Attack_Jump_Chop", "speed": 0.85, "windup": 0.6, "hits": [[0.62, 0.79]], "cancel": 1.25, "lunge": 12.0, "leap": true, "dmg": 140.0, "poise": 80.0, "range": [7.0, 22.0], "weight": 3.0, "track": 0.6, "cooldown": 2.5, "shock": 5.0},
			{"id": "spin", "anim": "2H_Melee_Attack_Spin", "speed": 0.95, "windup": 0.56, "hits": [[0.57, 1.40]], "multi": true, "cancel": 1.9, "lunge": 3.0, "dmg": 64.0, "poise": 40.0, "range": [0.0, 6.5], "weight": 2.0, "track": 0.5, "cooldown": 3.0},
			{"id": "thrust", "anim": "2H_Melee_Attack_Stab", "speed": 0.85, "windup": 0.34, "hits": [[0.33, 0.46]], "cancel": 0.95, "lunge": 6.0, "dmg": 104.0, "poise": 60.0, "range": [4.0, 11.0], "weight": 2.0, "track": 0.34, "cooldown": 1.5},
		],
	},
}

## Damage of a player's attack with their weapon and attributes.
static func player_damage(weapon_id: String, attack: Dictionary) -> float:
	var w: Dictionary = WEAPONS[weapon_id]
	var s := float(GameState.attr("strength") - 10)
	var d := float(GameState.attr("dexterity") - 10)
	return float(attack["dmg"]) * (1.0 + 0.035 * s * float(w["scale_str"]) + 0.035 * d * float(w["scale_dex"]))

static func shield_for(weapon_id: String, shield_id: String) -> Dictionary:
	if int(WEAPONS[weapon_id]["hands"]) == 2:
		return BLADE_GUARD
	return SHIELDS.get(shield_id, SHIELDS["round"])
