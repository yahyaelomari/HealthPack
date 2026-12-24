-- Which ingredients must not be taken together. A small list for this demo, put together by hand from what the drug
-- labels say: the free interaction service of the NLM ended in 2024. NOT for the care of real patients.
CREATE TABLE drug_interaction (
    ingredient_a varchar(32) NOT NULL,
    ingredient_b varchar(32) NOT NULL,
    severity     varchar(16) NOT NULL CHECK (severity IN ('CONTRAINDICATED', 'MAJOR', 'MODERATE')),
    effect       text        NOT NULL,
    PRIMARY KEY (ingredient_a, ingredient_b),
    -- A pair is stored once, whichever way round it is asked for
    CONSTRAINT chk_drug_interaction_order CHECK (ingredient_a < ingredient_b)
);
CREATE INDEX idx_drug_interaction_b ON drug_interaction (ingredient_b);

INSERT INTO drug_interaction (ingredient_a, ingredient_b, severity, effect) VALUES
    ('10689', '8123', 'CONTRAINDICATED', 'Serotonin syndrome and seizures.'), -- tramadol, phenelzine
    ('136411', '4917', 'CONTRAINDICATED', 'Blood pressure can drop to a life-threatening level.'), -- sildenafil, nitroglycerin
    ('1656328', '29046', 'CONTRAINDICATED', 'The face and the airway can swell. At least 36 hours have to pass between the two.'), -- sacubitril, lisinopril
    ('21212', '36567', 'CONTRAINDICATED', 'Much more simvastatin stays in the blood, which can destroy muscle and damage the kidneys.'), -- clarithromycin, simvastatin
    ('2551', '57258', 'CONTRAINDICATED', 'Much more tizanidine stays in the blood, which causes low blood pressure and deep sedation.'), -- ciprofloxacin, tizanidine
    ('2556', '8123', 'CONTRAINDICATED', 'Serotonin syndrome, which can be fatal.'), -- citalopram, phenelzine
    ('28031', '36567', 'CONTRAINDICATED', 'Much more simvastatin stays in the blood, which can destroy muscle and damage the kidneys.'), -- itraconazole, simvastatin
    ('28031', '596', 'CONTRAINDICATED', 'Much more alprazolam stays in the blood, which causes long and deep sedation.'), -- itraconazole, alprazolam
    ('358263', '4917', 'CONTRAINDICATED', 'Blood pressure can drop to a life-threatening level.'), -- tadalafil, nitroglycerin
    ('36437', '8123', 'CONTRAINDICATED', 'Serotonin syndrome, which can be fatal.'), -- sertraline, phenelzine
    ('36567', '6135', 'CONTRAINDICATED', 'Much more simvastatin stays in the blood, which can destroy muscle and damage the kidneys.'), -- simvastatin, ketoconazole
    ('4493', '8123', 'CONTRAINDICATED', 'Serotonin syndrome, which can be fatal.'), -- fluoxetine, phenelzine
    ('596', '6135', 'CONTRAINDICATED', 'Much more alprazolam stays in the blood, which causes long and deep sedation.'), -- alprazolam, ketoconazole
    ('10180', '11289', 'MAJOR', 'Warfarin works more strongly. Check the INR and lower the dose.'), -- sulfamethoxazole, warfarin
    ('10689', '36437', 'MAJOR', 'Serotonin syndrome and seizures are more likely.'), -- tramadol, sertraline
    ('10689', '4493', 'MAJOR', 'Serotonin syndrome and seizures are more likely, and tramadol relieves less pain.'), -- tramadol, fluoxetine
    ('10829', '6851', 'MAJOR', 'The bone marrow can stop making blood cells.'), -- trimethoprim, methotrexate
    ('11289', '1191', 'MAJOR', 'Serious bleeding is more likely.'), -- warfarin, aspirin
    ('11289', '21212', 'MAJOR', 'Warfarin works more strongly. Check the INR.'), -- warfarin, clarithromycin
    ('11289', '4450', 'MAJOR', 'Warfarin works more strongly. Check the INR and lower the dose.'), -- warfarin, fluconazole
    ('11289', '5640', 'MAJOR', 'Serious bleeding is more likely, above all in the stomach.'), -- warfarin, ibuprofen
    ('11289', '6922', 'MAJOR', 'Warfarin works more strongly. Check the INR and lower the dose.'), -- warfarin, metronidazole
    ('11289', '703', 'MAJOR', 'Warfarin works more strongly, for weeks after amiodarone is stopped.'), -- warfarin, amiodarone
    ('11289', '7258', 'MAJOR', 'Serious bleeding is more likely, above all in the stomach.'), -- warfarin, naproxen
    ('1256', '519', 'MAJOR', 'Azathioprine can rise to a level that stops the bone marrow from making blood cells.'), -- azathioprine, allopurinol
    ('21212', '3407', 'MAJOR', 'Digoxin can rise to a toxic level.'), -- clarithromycin, digoxin
    ('21212', '83367', 'MAJOR', 'More atorvastatin stays in the blood, which can damage muscle.'), -- clarithromycin, atorvastatin
    ('2556', '26225', 'MAJOR', 'Both prolong the QT interval, which can cause a dangerous heart rhythm.'), -- citalopram, ondansetron
    ('29046', '42351', 'MAJOR', 'Lithium can rise to a toxic level.'), -- lisinopril, lithium carbonate
    ('29046', '52175', 'MAJOR', 'Low blood pressure, high potassium and kidney failure are more likely, without a benefit.'), -- lisinopril, losartan
    ('29046', '9997', 'MAJOR', 'Potassium can rise to a dangerous level.'), -- lisinopril, spironolactone
    ('32968', '7646', 'MAJOR', 'Clopidogrel works less well, so a clot is more likely. Pantoprazole is an alternative.'), -- clopidogrel, omeprazole
    ('3407', '703', 'MAJOR', 'Digoxin can rise to a toxic level.'), -- digoxin, amiodarone
    ('36567', '703', 'MAJOR', 'Muscle damage is more likely. Not more than 20 mg of simvastatin a day.'), -- simvastatin, amiodarone
    ('42351', '5487', 'MAJOR', 'Lithium can rise to a toxic level.'), -- lithium carbonate, hydrochlorothiazide
    ('42351', '5640', 'MAJOR', 'Lithium can rise to a toxic level.'), -- lithium carbonate, ibuprofen
    ('42351', '7258', 'MAJOR', 'Lithium can rise to a toxic level.'), -- lithium carbonate, naproxen
    ('52175', '9997', 'MAJOR', 'Potassium can rise to a dangerous level.'), -- losartan, spironolactone
    ('5640', '6851', 'MAJOR', 'Methotrexate can rise to a toxic level.'), -- ibuprofen, methotrexate
    ('596', '7804', 'MAJOR', 'Deep sedation and slow breathing, which can be fatal.'), -- alprazolam, oxycodone
    ('10582', '1897', 'MODERATE', 'Less levothyroxine is absorbed. Take them at least four hours apart.'), -- levothyroxine, calcium carbonate
    ('10582', '24947', 'MODERATE', 'Less levothyroxine is absorbed. Take them at least four hours apart.'), -- levothyroxine, ferrous sulfate
    ('1191', '5640', 'MODERATE', 'Ibuprofen can cancel the protection that aspirin gives the heart, and bleeding is more likely.'), -- aspirin, ibuprofen
    ('17767', '36567', 'MODERATE', 'More simvastatin stays in the blood. Not more than 20 mg of simvastatin a day.'), -- amlodipine, simvastatin
    ('1897', '2551', 'MODERATE', 'Less ciprofloxacin is absorbed. Take it two hours before the calcium.'), -- calcium carbonate, ciprofloxacin
    ('29046', '5640', 'MODERATE', 'Blood pressure is controlled less well, and the kidneys can suffer.'), -- lisinopril, ibuprofen
    ('3407', '4603', 'MODERATE', 'Low potassium makes digoxin more toxic. Check the potassium.'), -- digoxin, furosemide
    ('52175', '5640', 'MODERATE', 'Blood pressure is controlled less well, and the kidneys can suffer.'), -- losartan, ibuprofen
    ('5640', '8640', 'MODERATE', 'An ulcer or bleeding in the stomach is more likely.'); -- ibuprofen, prednisone
