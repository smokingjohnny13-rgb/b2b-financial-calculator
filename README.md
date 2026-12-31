# NotaBigDeal 2.0 · What does a discount cost?

**English** · [Русский](README_RU.md) · [Website and live examples](https://smokingjohnny13-rgb.github.io/b2b-financial-calculator/) · [Release notes](CHANGELOG.md)

A buyer wants a 10% discount. With a unit cost of 100, a price cut from 150 to 135 takes profit from 50 to 35 per unit. That is a **30% drop in profit** at the same volume. See the difference before you agree.

**[Download the v2.0.1 APK](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/releases/download/v2.0.1/NotaBigDeal-v2.0.1.apk)** · Android 8.0+ · Free · English and Russian

<p align="center">
  <img src="assets/overview-en.webp" width="31%" alt="Deal overview" />
  <img src="assets/price-en.webp" width="31%" alt="Price and profit comparison" />
  <img src="assets/churn-en.webp" width="31%" alt="Churn and LTV" />
</p>

## Try a deal

1. Open **Deals → + New**. Enter a name, optionally add a client and select **Create**.
2. Choose **+ Add → Margin & Markup**. Enter 100 for cost and 150 for price. Return to the deal and save it.
3. Tap the price on the overview and enter 135. Compare **Now** and **After**. Margin falls from 33.33% to 25.93%.
4. **Cancel** leaves the price alone. **Apply** updates the draft. Open **Changes** and choose **Save** or **Save as…** to keep both versions.

Search the deal list by client, copy an offer or compare two deals. **Calculations** opens the catalog. **Clients** links customer profiles to their deals.

## Review the impact before saving

| Decision | Check |
| --- | --- |
| Pricing and promotions | Margin, markup, unit profit and sales required to maintain profit |
| Borrowing | Grace and regular payments, total payments, interest and early repayment |
| Import | Landed cost, recoverable VAT, inventory cost and reverse FOB |
| P&L | Profit or loss, payback and break-even volume |
| SaaS and sales | LTV, CAC, LTV/CAC, conversion between stages and won sales |

Check the assumptions. P&L uses an illustrative 20% of positive EBITDA. At zero churn the model has no finite LTV estimate. If a live rate is unavailable, check the last update and enter the agreed loan rate manually.

In the loan details, select **Check central bank rate → Check online**. For PLN the app reads the NBP reference rate. For KZT it reads the National Bank of Kazakhstan base rate. The source date and the time of the check may differ. The loan changes only when you select **Apply rate**.

## Reports and storage

- **Export** in the overview includes current edits. PDF and CSV include populated sections supported by the format. **Export list · CSV** produces a separate register.
- Signed-out deals stay on the device. For **Strict offline**, open **Deals → Archive & settings**, enable the option and reopen the app. This disables cloud sync, Google sign-in, online rates and document recognition.
- Update the stable 2.0.0 app in place. **NotaBigDeal Test** is a separate app. Local test deals do not transfer automatically. Keep the test app installed while you need its data.

[Build and verification](docs/verification.md) · [Financial checks](docs/financial-audit-F01-F14.md) · [Report a problem](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/issues)

[Privacy](https://smokingjohnny13-rgb.github.io/b2b-financial-calculator/privacy.html) · [AGPL-3.0-or-later](LICENSE) · [Licensing terms](NOTICE) · [Contact the author about commercial licensing](https://www.linkedin.com/in/snitkor)
