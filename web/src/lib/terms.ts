import type en from '@/words/en/terms.json';

export type Term = keyof typeof en;

/** What services write themselves: names of common tests, measurements and prices, and why an appointment is off. */
const OFFICIAL: Record<string, Term> = {
  'Systolic blood pressure': 'systolic',
  'Diastolic blood pressure': 'diastolic',
  'Heart rate': 'heartRate',
  'Respiratory rate': 'breathing',
  'Body temperature': 'temperature',
  'Body weight': 'weight',
  'Body height': 'height',
  'Body mass index (BMI) [Ratio]': 'bmi',
  'Oxygen saturation in Arterial blood by Pulse oximetry': 'oxygen',
  'Hemoglobin [Mass/volume] in Blood': 'hemoglobin',
  'Hematocrit [Volume Fraction] of Blood by Automated count': 'hematocrit',
  'Leukocytes [#/volume] in Blood by Automated count': 'leukocytes',
  'Erythrocytes [#/volume] in Blood by Automated count': 'erythrocytes',
  'Platelets [#/volume] in Blood by Automated count': 'platelets',
  'MCV [Entitic mean volume] in Red Blood Cells by Automated count': 'mcv',
  'Glucose [Mass/volume] in Serum or Plasma': 'glucose',
  'Sodium [Moles/volume] in Serum or Plasma': 'sodium',
  'Potassium [Moles/volume] in Serum or Plasma': 'potassium',
  'Chloride [Moles/volume] in Serum or Plasma': 'chloride',
  'Carbon dioxide, total [Moles/volume] in Serum or Plasma': 'carbonDioxide',
  'Calcium [Mass/volume] in Serum or Plasma': 'calcium',
  'Creatinine [Mass/volume] in Serum or Plasma': 'creatinine',
  'Urea nitrogen [Mass/volume] in Serum or Plasma': 'urea',
  'Glomerular filtration rate': 'filtration',
  'Hemoglobin A1c/Hemoglobin.total in Blood': 'a1c',
  'Cholesterol [Mass/volume] in Serum or Plasma': 'cholesterol',
  'Cholesterol in HDL [Mass/volume] in Serum or Plasma': 'hdl',
  'Cholesterol in LDL [Mass/volume] in Serum or Plasma by calculation': 'ldl',
  'Triglyceride [Mass/volume] in Serum or Plasma': 'triglycerides',
  'Alanine aminotransferase [Enzymatic activity/volume] in Serum or Plasma': 'alt',
  'Aspartate aminotransferase [Enzymatic activity/volume] in Serum or Plasma': 'ast',
  'Alkaline phosphatase [Enzymatic activity/volume] in Serum or Plasma': 'alkaline',
  'Bilirubin.total [Mass/volume] in Serum or Plasma': 'bilirubin',
  'Albumin [Mass/volume] in Serum or Plasma': 'albumin',
  'Protein [Mass/volume] in Serum or Plasma': 'protein',
  'Thyrotropin [Units/volume] in Serum or Plasma': 'tsh',
  'Thyroxine (T4) free [Mass/volume] in Serum or Plasma': 't4',
  'C reactive protein [Mass/volume] in Serum or Plasma': 'crp',
  'Troponin I.cardiac [Mass/volume] in Serum or Plasma': 'troponin',
  'INR in Platelet poor plasma by Coagulation assay': 'inr',
  'Prothrombin time (PT)': 'prothrombin',
  'Ferritin [Mass/volume] in Serum or Plasma': 'ferritin',
  'Cobalamin (Vitamin B12) [Mass/volume] in Serum or Plasma': 'b12',
  '25-hydroxyvitamin D3 [Mass/volume] in Serum or Plasma': 'd3',
  'CBC panel - Blood by Automated count': 'bloodCount',
  'Basic metabolic 2000 panel - Serum or Plasma': 'metabolic',
  'Comprehensive metabolic 2000 panel - Serum or Plasma': 'metabolicFull',
  'Lipid 1996 panel - Serum or Plasma': 'lipids',
  'Hepatic function 2000 panel - Serum or Plasma': 'liver',
  'Fasting glucose [Mass/volume] in Serum or Plasma': 'fastingGlucose',
  'Glucose [Mass/volume] in Blood': 'bloodGlucose',
  'Glucose [Mass/volume] in Urine by Test strip': 'urineGlucose',
  'Protein [Mass/volume] in Urine by Test strip': 'urineProtein',
  'Platelet [Entitic mean volume] in Blood by Automated count': 'plateletVolume',
  'Visit at the clinic': 'visitClinic',
  'Emergency visit': 'visitEmergency',
  'Stay at the clinic, for a day': 'visitStay',
  'Video visit': 'visitVideo',
  'Taking a blood sample': 'bloodSample',
  'Basic blood test': 'basicBlood',
  'Full blood test': 'fullBlood',
  'Urine test': 'urineTest',
  'X-ray of one part of the body': 'xray',
  'Ultrasound': 'ultrasound',
  'Recording of the heartbeat': 'ecg',
  'Injection': 'injection',
  'Vaccination': 'vaccination',
  'Cleaning and dressing a wound': 'wound',
  'Written medical report': 'report',
  'The patient has died': 'died',
};

/** Long for the official name of the filtration rate, which ends with the formula it is calculated with. */
const FILTRATION = 'Glomerular filtration rate';

/**
 * What people call a test, a measurement or a price, in their language. Whatever isn't on the list above keeps the name
 * it came with, in English: names of drugs and diagnoses belong to RxNorm and ICD-10, and a wrong translation is worse
 * than none.
 */
export function named(name: string, t: (term: Term) => string): string {
  const term = name.startsWith(FILTRATION) ? OFFICIAL[FILTRATION] : OFFICIAL[name];
  return term ? t(term) : name;
}
