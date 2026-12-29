# Arsenal Graft Component Contract

Public schema contract for built-in modification components referenced by datapack templates under `data/<namespace>/arsenal_modifications/*.json`.
`TemplateAuditTest` validates that every component `type` declared by shipped templates is both registered in `ComponentFactory` and documented below.

## Modification Components

Modification templates live in `data/<namespace>/arsenal_modifications/*.json`.
Each template has a `components` array. Component instances are copied when a modification is installed, then saved in the player's modification NBT.

Template-level survival gates:

- `chipCost`: number of `arsenalgraft:graft` chips consumed by survival installs (base scheme: early=1 / mid=2 / late=3 / endgame=6).
- `requirements`: optional extra item gates, written as `{ "item": "<id>", "count": n }`, validated and consumed on the server only after the install succeeds.
- `requires`: optional external mod dependency gate. Templates whose dependencies are missing cannot be installed.

Built-in configurable components:

- `inventory`: Item storage for a modification.
  - `slots`: number of slots.
  - `slotType`: physical/logical slot category, defaults to `INTERNAL`.
  - `slotFilter`: accepted item kind, defaults to `ANY`.
  - `SPELL_BOOK`: accepts Iron's Spells `ISpellContainer` items through reflection.
- `attribute`: Static attribute modifiers carried by the modification.
  - `attribute` + `value` (alias `amount`) + optional `operation`: one modifier, default `ADDITION`; `MULTIPLY_BASE` / `ADD_MULTIPLIED_BASE` / `MULTIPLY_TOTAL` / `ADD_MULTIPLIED_TOTAL`.
  - `modifiers`: object form `{ "<attribute id>": { "amount": n, "operation": "..." } }` for multi-attribute pieces.
  - Modifier ids derive from the instance slot id so respawn/login/toggle re-installs stay idempotent.
- `effect`: Continuous potion effects, refreshed by `tick` every 20 ticks and removed on uninstall/deactivate.
  - `effects`: array of `{ "effect": "<id>", "amplifier": n, "ambient": bool, "visible": bool }`.
- `heterograft`: Multi-arm holding component.
  - `preset`: `six_arms`, `combat`, or `hybrid`.
  - `slots`: optional total slot count for custom layouts.
  - `arms`: custom entries with `slot`, `gripType`, and `itemFilter`.
- `void_aspect`: Back-mounted floating spell-book conduit.
  - Paired with an `inventory` component using `slotFilter: "SPELL_BOOK"`.
  - `maxConcurrentCasts`: per-tick conduit cast limit, clamped to 1-3.
  - `cooldownModifier`, `manaModifier`: conduit modifiers applied against Iron's Spells gates.
- `hex_core`: Magic-side casting conduit.
  - `preset`: `echo_chamber`, `prismatic_eye`, `neural_link`, or `arcane_hand`.
  - `maxConcurrentCasts`: per-tick conduit cast limit, clamped to 1-10.
  - `cooldownModifier`, `manaModifier`: Iron's Spells gate modifiers.
  - `spellLevelBonus`: Iron's Spells overcast level bonus, clamped to 0-5.
- `auto_attack`: Combat intelligence chip behavior.
  - `multiWeaponEnabled`, `minCooldownPercent`, `maxTargetDistance`, `auraEnabled`, `auraScanInterval`, `targetPlayers`, `targetNeutralMobs`, `targetMode` (`AOE` / `LOCK`), `triggerMode` (`LEFT_CLICK` / `HOLD` / `AUTO`).
- `spell_targeting`: Magic-side combat chip for Void Aspect spell targeting.
  - `maxTargetDistance` (1-48), `scanInterval`, `targetMode` (`AOE` / `LOCK`), `targetPlayers`, `targetNeutralMobs`, `autoFaceTarget`.
- `regen`: Passive health regeneration.
  - `healPerPulse`: HP restored per pulse.
  - `intervalTicks`: ticks between pulses while below max health.
- `genetic`: Biotic ascension component (`kind`: `muscle`, `inertia`, or `reconstruction`; `damage`: base action damage). Instance stores metabolic debt, fatigue, cooldown, and recovery window.
- `arcane_art`: Native arcane arts component (`kind`: `cataclysm`, `gravity`, or `incarnation`; `damage`, `mana`, `recovery`).
- `active_skill`: Server-authoritative active skill (`kind`, optional `cooldown`, `power`, and `resource_cost`). Instances persist `Kind`, `Cooldown`, `Power`, and `ResourceCost`.
- `ranged_weapon`: Mechanical ranged armament (`kind`: `laser` or `missile`; `chargeTicks`, `intervalTicks`, `range`, `damage`, `powerCost`, `heat`).
