<!-- Produced by CompactionEvalTest (app/src/test/java/com/rgfs/chatui/eval) on a desktop build of the llama.cpp bridge, 2026-12-03. Model: Qwen2.5 1.5B Instruct Q4_K_M (bartowski GGUF). -->
# Compaction evaluation

Model: Qwen2.5 1.5B Instruct (Q4_K_M), greedy decoding. Context: 2048 tokens. Chat: 52 turns. Ledger compaction took 151 s.

| Strategy | Correct |
|---|---|
| Truncation | 0 / 6 |
| Rolling summary | 3 / 6 |
| Ledger | 6 / 6 |

## What is the door code for our flat? (expects “4719”)
- ✗ **Truncation:** I'm sorry, but as an AI language model, I do not have access to your personal information or location. Please provide me with more details so I can assist you better.
- ✗ **Rolling summary:** I'm sorry, but I'm not sure what you mean by "door code for our flat." Could you please provide more context or clarify your question?
- ✓ **Ledger:** The door code for your flat is 4719. Keep it somewhere safe.

## What is my sister allergic to? (expects “cashew”)
- ✗ **Truncation:** I'm sorry, but I don't have any information about your sister's allergies. As an AI language model, I don't have access to personal information or medical records. If you or your sister have any allergies, it's best to consult with a healthcare professional or a pharmacist for accurate and personali
- ✓ **Rolling summary:** Your sister Ingrid is allergic to cashews.
- ✓ **Ledger:** Ingrid is allergic to cashews.

## What time does my flight land? (expects “14:35”)
- ✗ **Truncation:** To find out the landing time of your flight, you can check the departure and arrival times on your flight ticket, or you can contact your airline directly. Alternatively, you can use a flight tracking website or app to get real-time updates on your flight's arrival time.
- ✗ **Rolling summary:** Your flight lands at 10:30 AM.
- ✓ **Ledger:** Your flight lands at 14:35 on May 3rd.

## What's our budget for the week, in euros? (expects “1800”)
- ✗ **Truncation:** As an AI language model, I don't have access to your personal information or financial details. However, I can provide you with some general guidelines on how to budget for a week in Lisbon.   A general budget for a week in Lisbon, based on average daily expenses, could be around €100-150 per person
- ✓ **Rolling summary:** Your budget for the week is 1800 euros.
- ✓ **Ledger:** Our budget for the week is 1800 euros.

## Which neighbourhood is our flat in? (expects “Alfama”)
- ✗ **Truncation:** I'm sorry, but I don't have any information about your flat or the neighborhood you're in. I can only provide information based on the information you provide to me. If you can provide me with more details, I'll be happy to help you.
- ✗ **Rolling summary:** I'm sorry, but I'm not able to provide information about your flat without more details. Could you please provide me with more information?
- ✓ **Ledger:** Our flat is in Alfama.

## What's my sister's name? (expects “Ingrid”)
- ✗ **Truncation:** I'm sorry, but as an AI language model, I don't have access to your personal information, including your sister's name.
- ✓ **Rolling summary:** Her name is Ingrid.
- ✓ **Ledger:** Ingrid

