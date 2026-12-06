# What actually teaches memorisation, and what Mutqin does about it

This note records the research behind the Hifz flow, so a future change to the
schedule is a decision rather than a feeling. It is deliberately blunt about
what is proven and what is not.

## The short answer

The app's existing four-stage ladder — **listen → echo → fill → recall** — is
already built on the two findings with the strongest evidence: a correct model
before production, and retrieval with fading cues instead of re-reading. The
weak part was **long-term review**, which was a flat seven-day cycle. That has
been replaced by a gap that grows with successful recall and collapses after a
weak one.

## What the evidence says

| Finding | Evidence | What it means here |
| --- | --- | --- |
| Spaced practice beats massed practice | Cepeda et al. (2006) meta-analysis of 317 experiments: distributed practice is roughly 15% better for long-term retention; the best gap grows with the retention horizon | Reviews are scheduled on separate days, never "finish the page today" |
| Retrieval beats re-reading | Roediger & Karpicke (2006): after a week, self-testing retained 61% vs 40% after repeated study; spaced-retrieval meta-analysis g = 0.74 (Latimier et al., 2020) | The last two stages hide the text. Only a passed Recall is credited |
| Expanding intervals are not proven superior to equal spacing | Latimier et al. (2020): no significant advantage for expanding schedules (g = 0.034) | The ladder is an evidence-informed heuristic, not a claim of optimum |
| Meaningful chunks help working memory | General chunking research (e.g. Chen & Cowan, 2009); hifz practice commonly treats the ayah as the unit (Saleem, 2015, qualitative thesis) | The lesson unit is the ayah; long ayat can be split |
| A model recitation helps pronunciation and tajweed | Standard talaqqi practice; Kang et al. (2013) found retrieval-before-answer beat hear-and-imitate for vocabulary | Listening is the model and the check, never the substitute for recall |
| Sleep supports consolidation, but not identically for every task | Payne et al. (2012) for verbal paired associates; Holz et al. (2012) found motor and verbal effects differ | No hard "review before bed" rule is imposed |
| Interleaving helps discrimination between similar material | Carvalho & Goldstone (2014); mixed results reviewed in Firth et al. (2021) | Old passages stay in rotation rather than being retired |
| Sabaq / sabqi / manzil is documented practice, not a tested protocol | Descriptive and small classroom studies; one four-week study found no significant effect of the three-block structure itself | The traditional structure is kept because it is legible to learners, but its timing is not presented as proven |

## What changed in the code

`core/hifz/HifzPlan.kt`

- `MANZIL_REVIEW_GAPS_DAYS = [1, 3, 7, 14, 30, 60]`.
- `reviewGapDays(consecutivePasses)` picks the gap; a failed review (below
  `REVIEW_PASS_MARK = 80`) breaks the run, so a fading passage returns tomorrow.
- `isBlockDue` uses that gap for Manzil. Sabaq and Sabqi remain daily, because
  new and recent material is what decays fastest.

The key behaviour to preserve: **never mark a passage "done"**. A successful
review buys a longer gap, not retirement.

## What is deliberately *not* claimed

- There is no controlled study establishing an optimal interval sequence, a
  fixed session length, or ayah-versus-page chunk size for Qur'an memorisation.
- The exact numbers `1, 3, 7, 14, 30, 60` are a product decision informed by the
  direction of the evidence, not a validated formula. They should be revisited
  against real retention data — pass rates at each gap — rather than defended.
- The app measures recitation accuracy with its own recogniser. That is a proxy
  for recall quality, not a teacher's judgement, and it should not be described
  as one.

## Sources

- Cepeda, N. J. et al. (2006). Distributed practice in verbal recall tasks.
  http://wixtedlab.ucsd.edu/publications/wixted/Cepeda_et_al_%282006%29.pdf
- Cepeda, N. J. et al. (2008). Spacing effects in learning.
  https://www.yorku.ca/ncepeda/publications/CVRWP2008.pdf
- Latimier, A. et al. (2020). A meta-analytic review of spaced retrieval.
  https://link.springer.com/article/10.1007/s10648-020-09572-8
- Roediger, H. L. & Karpicke, J. D. (2006). Test-enhanced learning.
  https://learninglab.psych.purdue.edu/downloads/2006/2006_Roediger_Karpicke_PsychSci.pdf
- Payne, J. D. et al. (2012). Sleep promotes analogical consolidation / verbal
  memory. https://journals.plos.org/plosone/article?id=10.1371/journal.pone.0033079
- Holz, J. et al. (2012). The timing of learning before night-time sleep.
  https://journals.plos.org/plosone/article?id=10.1371/journal.pone.0040963
- Kang, S. H. K. et al. (2013). Retrieval attempts enhance learning.
  https://link.springer.com/article/10.3758/s13423-013-0450-z
- Carvalho, P. F. & Goldstone, R. L. (2014). Putting category learning to the
  test. https://www.frontiersin.org/journals/psychology/articles/10.3389/fpsyg.2014.00936/full
