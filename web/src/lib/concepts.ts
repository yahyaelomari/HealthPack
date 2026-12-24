'use server';

import type { ResultOf } from 'gql.tada';
import type { Answer } from './answer';
import { ask, graphql } from './bff';

const FIND = graphql(`
  query Find($category: ConceptCategory!, $text: String!) {
    concepts(category: $category, text: $text) {
      code
      display
      unit
    }
  }
`);

const FIND_LAB_TESTS = graphql(`
  query FindLabTests($text: String!) {
    panels: concepts(category: PANEL, text: $text) {
      code
      display
      unit
    }
    single: concepts(category: MEASUREMENT, text: $text) {
      code
      display
      unit
    }
  }
`);

export type Concept = ResultOf<typeof FIND>['concepts'][number];
/** A laboratory can be asked for one value, or for a panel of values that belong together. */
export type ConceptKind = 'DIAGNOSIS' | 'MEASUREMENT' | 'DRUG' | 'LAB_TEST';

/** Diagnoses, drugs and tests by their names, from the official lists. */
export async function findConcepts(kind: ConceptKind, text: string): Promise<Answer<Concept[]>> {
  if (kind === 'LAB_TEST') {
    const answer = await ask(FIND_LAB_TESTS, { text });
    return answer.ok ? { ok: true, data: [...answer.data.data.panels, ...answer.data.data.single] } : answer;
  }
  const answer = await ask(FIND, { category: kind, text });
  return answer.ok ? { ok: true, data: answer.data.data.concepts } : answer;
}
