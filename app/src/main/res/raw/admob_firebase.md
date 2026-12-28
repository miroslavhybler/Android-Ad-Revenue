# Did the new ad placement help?

If ad earnings and active users both grow by **20%**, revenue per active user **stays flat**.

Link your AdMob app to Firebase to explore these reports in **AdMob** and **Google Analytics**. Ad Revenue still shows AdMob Network reports.

## AdMob · Ads Activity

- **Ad viewer rate** tells you what share of active users saw an ad.

- Compare ad earnings per active user (**Ads ARPU**) with earnings per ad viewer (**Ads ARPV**).

## AdMob · User Activity

- Compare **impressions per session** with **sessions per active user**. Are people seeing more ads per visit but opening the app less often?

- **Rewarded events (%)** shows how often a rewarded ad impression led to a reward.

## AdMob · Cohort

Compare groups who installed before and after the change. Check **day 7 retention** alongside **day 7 Ads LTV**, the ad revenue per install through that day.

## Google Analytics · Publisher ads

Break down **revenue and impressions** by ad unit or format to see which placements drove the change.

## How to link your app

1. Enable Google Analytics in your Firebase project. Add the **Google Analytics for Firebase SDK** and a current **Google Mobile Ads SDK** to your app.

2. To export earnings to Analytics, first enable **impression-level ad revenue** in AdMob.

3. In AdMob, open **Settings → Linked services**. Expand your app, enable Firebase linking and select the matching Firebase app and project.
