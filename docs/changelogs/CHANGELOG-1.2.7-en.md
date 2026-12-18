1.2.7 changes (guide text only; no gameplay change)

- Viventrum guide `page1`: taming item now reads `Diamond (wild only)`, so it no longer implies diamond taming is part of the survival acquisition flow.
- Added guide page 6, "Obtaining & Taming":
  - Using a Viventrum Package releases an already-tamed companion (it sits, then follows you).
  - Wild Viventrums do not spawn naturally; only the Viventrum Spawn Egg (creative) or commands create wild ones, and they are tamed with Diamonds (1 in 3 tries each).
- Corrected guide page 3's mode cycle text to match the actual code order: Sitting -> Following -> Patrolling (it used to say Sitting -> Patrolling -> Following).
- Added a tooltip line to the Viventrum Package: "Releases an already-tamed Viventrum." (the existing "Contains user manual" line is kept).
- Gameplay is identical to 1.2.6: the package still calls `tame(player)` and sits the companion; no natural spawn is added; the diamond taming branch is not removed; 1/3 chance, 24 wild HP and 40 tamed HP are unchanged.
- Only en_us and zh_cn were updated (the guide text keys exist only in those two locales).
