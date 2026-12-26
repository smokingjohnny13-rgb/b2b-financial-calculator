# NotaBigDeal · B2B deal calculator for Android

**English** · [Русский](README_RU.md)

> “We agreed on 5% last week. Can you add a 3% rebate?”

**NotaBigDeal** keeps track of what you’ve already given away. Before you say yes, check what the next concession costs, what the buyer offered in return and how much margin you have left. Right on your Android phone, even offline.

**[Download the v1.6.0 APK](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/releases/download/v1.6.0/NotaBigDeal-v1.6.0.apk)** · Android 8.0+ · [Website](https://smokingjohnny13-rgb.github.io/b2b-financial-calculator/) · [Latest release](https://github.com/smokingjohnny13-rgb/b2b-financial-calculator/releases/tag/v1.6.0)

## Pick up where the last meeting ended

Open **Pricing → Negotiation Memory**. Save the opening offer, set a margin floor and record each round. Only accepted terms change the running total. Revisit any offer to try a different response without rewriting the history.

On a $100,000 order that costs you $70,000, a 5% discount cuts profit from $30,000 to $25,000. Add a 3% rebate on the original order value and you keep $22,000. **You’ve given up $8,000, or 26.67% of your starting profit.** Base the rebate on the discounted invoice instead and you keep $22,150.

## “Give us 5% off and we’ll order 10% more.” Would you take it?

Say you sell 1,000 units at $100 each. Each unit costs you $70. Here’s how the offer plays out if your unit cost stays the same.

| Terms | Unit price | Order size | Gross profit |
| --- | ---: | ---: | ---: |
| Usual order | $100 | 1,000 | $30,000 |
| Buyer’s offer | $95 | 1,100 | $27,500 |
| Volume needed to keep your profit | $95 | 1,200 | $30,000 |

You’d ship 100 more units and earn **$2,500 less**. You need **20% more volume** to keep your gross profit.

**“We can do $95 if you order at least 1,200 units.”**

Try your own numbers under **Pricing → Promo Lift**. If the buyer can’t commit to more volume, use **Give-Get** to see how much faster they’d need to pay or how far they’d need to trim their rebate.

**What if the extra volume is only a promise?** In **Pricing → Concession risk**, compare a full, partial or unchanged order. At 1,300 units you earn $32,500. At 1,000 you earn $25,000. With just those two outcomes, you need a **two-thirds chance** of the larger order to break even. Enter your own odds or see how past orders and payment delays would play out today.

**5% now or 5% in six months?** Under **Finance → Deferred rebate**, enter the payout date and cost of capital. Compare both options in today’s money on the same invoice amount.

<p align="center">
  <img src="app/src/main/assets/screenshots/price_waterfall.jpg" width="30%" alt="Price waterfall showing what the supplier keeps" />
  <img src="app/src/main/assets/screenshots/deal_approval.jpg" width="30%" alt="Deal margin and risk score" />
  <img src="app/src/main/assets/screenshots/executive_one_pager.jpg" width="30%" alt="Negotiation brief with walk-away limits" />
</p>

## More questions you can answer in the room

**“What do we make on each unit the retailer sells?”** Start with the shelf price. The price waterfall shows how VAT, the retailer’s margin, discounts, rebates and delivery affect your proceeds. See what’s left per unit and how it compares with your cost.

**“Should we offer a discount for paying now instead of in 60 days?”** Compare both options using your cost of capital. If you have to pay your supplier first, estimate the cash gap and compare invoice factoring with a bank overdraft.

**“How high can we go on the purchase price?”** Set a target cost per unit at your warehouse. The landed cost calculator works backwards from that budget to find the highest FOB price you can afford after freight, duties and import VAT.

**“What if interest rates move?”** Model a floating-rate loan. Set separate monthly payments during and after the grace period to see how they affect the loan term and total interest. Check central bank rates for eight currencies, with a source and date for each quote.

## From the first offer to the final numbers

- **Before the meeting**, photograph a document, check the terms the AI scanner picks up and bring them into your calculation.
- **At the table**, review deal risks, test how changes in price, volume or exchange rates affect profit, and share a PDF or a CSV your team can open in Excel.
- **After delivery**, compare actual results with the plan under **Import & P&L**. See how much of the profit difference came from price, volume, unit cost, payment delays and penalties.

Save customer terms and deal scenarios in the **Vault** so you can pick up where you left off at the next meeting.

**For a private meeting**, turn on **Strict offline** in the Vault and reopen the app. It skips cloud sign-in, sync, AI scanning, online audits and live rates. Negotiation Memory stays on this device even after you switch back. Delete a negotiation from its own history.

**Core calculations work offline.** Document scanning, fresh exchange and policy rates, and deal sync with a Google account require internet access. The app is available in English and Russian.

---

[Privacy](https://smokingjohnny13-rgb.github.io/b2b-financial-calculator/privacy.html) · [AGPL-3.0-or-later](LICENSE) · [Licensing terms](NOTICE) · [Contact the author about commercial licensing](https://www.linkedin.com/in/snitkor)
