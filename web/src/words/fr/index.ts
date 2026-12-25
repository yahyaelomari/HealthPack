import chat from './chat.json';
import doctor from './doctor.json';
import facts from './facts.json';
import office from './office.json';
import patient from './patient.json';
import problems from './problems.json';
import shared from './shared.json';
import start from './start.json';
import terms from './terms.json';

const words = { ...shared, start, patient, chat, doctor, office, facts, problems, terms };

export default words;
