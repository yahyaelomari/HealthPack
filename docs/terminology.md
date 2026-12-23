# Codes for diagnoses, measurements and drugs

HealthPack never stores a diagnosis as free text. It stores a code from an official list, and terminology-service knows what each code means. Other services ask it over gRPC before they save one.

| List | Used for | Example |
|---|---|---|
| ICD-10-CM | Diagnoses | `I10`, essential (primary) hypertension |
| LOINC | Measurements, and panels of lab tests | `4548-4`, hemoglobin A1c in blood |
| RxNorm | Drugs with their strength and form, and what they consist of | `855332`, warfarin sodium 5 MG Oral Tablet |

SNOMED CT is not here: it needs a license in most countries.

## Which codes are there

A new installation has 271 common codes. The migration `V2__starter_codes.sql` brings them, so everything works without a download. For the complete lists:

```bash
scripts/terminology-data.sh          # after terminology-service has started once; about 80 MB
```

That loads 74,879 diagnoses and 18,044 drugs and ingredients. ICD-10-CM changes every October and RxNorm every month. Running the script with a newer release adds new codes and marks the withdrawn ones. A withdrawn code can still be read, because old records use it, but it is no longer offered in a search.

LOINC needs a free account, so the script doesn't load it. The starter codes cover the vital signs and the most common blood tests.

## What happens when a code is saved

A request to clinical-service has only the code. The service asks for its official text and stores both, so a record can't say "8480-6, body weight".

| Answer | What the caller gets |
|---|---|
| The code is known | It is saved with its official text |
| It doesn't exist, was withdrawn, or is something else, such as a drug where a diagnosis belongs | 400 |
| terminology-service is down or takes longer than 2 seconds | 503, and nothing is saved |

A code that nobody checked would stay wrong for years, so an outage stops the entry instead of letting it through. The text is stored too: an old record keeps the words that the practitioner saw, even when the official text changes later.

The unit isn't checked. LOINC allows several for most measurements, and the usual one is only a suggestion.

## How a code is looked up

1. In the memory of this copy of the service (Caffeine, one hour).
2. In Redis, which all copies share (24 hours).
3. In PostgreSQL.

The caches only save work. When Redis is down, the database answers. An unknown code is not remembered, so it is found as soon as it is loaded. After a new release, a changed text can take a day to appear everywhere.

A search goes straight to the database. A trigram index finds any part of a word among 90,000 texts: "myocardial infarction" takes about 6 ms, and "fracture", which is in thousands of them, about 0.1 seconds.

## Which drugs act on each other

An interaction belongs to ingredients, not to products. "Sulfamethoxazole 800 MG / trimethoprim 160 MG" acts on warfarin because of its first ingredient. So each drug is split into its ingredients, and every pair is compared with a table.

**That table is a demo of 49 well-known pairs, put together by hand. It is not for the care of real patients.** The National Library of Medicine ended its free interaction service in January 2024, and complete lists are sold by companies such as First Databank. A real clinic would put one of those behind the same gRPC call.

| Severity | Means |
|---|---|
| `CONTRAINDICATED` | Never together. It takes a written reason to prescribe it anyway |
| `MAJOR` | Can do lasting harm. Avoid it, or watch the patient closely |
| `MODERATE` | Can make a condition worse, or a drug work less well |

## Sources

- **ICD-10-CM**, fiscal year 2027: National Center for Health Statistics, [CDC](https://www.cdc.gov/nchs/icd/icd-10-cm/files.html). Public domain.
- **RxNorm**, Current Prescribable Content of December 2026: [National Library of Medicine](https://www.nlm.nih.gov/research/umls/rxnorm/docs/prescribe.html). Public domain. The NLM doesn't endorse this project.
- **LOINC**: this material contains content from [LOINC](https://loinc.org). LOINC is copyright © Regenstrief Institute, Inc. and the Logical Observation Identifiers Names and Codes (LOINC) Committee and is available at no cost under the [license](https://loinc.org/license). LOINC® is a registered United States trademark of Regenstrief Institute, Inc.

The usual units next to the LOINC codes were added by hand.
