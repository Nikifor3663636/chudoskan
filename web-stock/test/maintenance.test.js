// «Технічна перерва» у вебадмінці.
import assert from 'node:assert/strict';
import test from 'node:test';
import { MAINTENANCE_DEFAULT, maintenanceOffQuestion, maintenanceState, maintenanceText } from '../src/maintenance.js';

test('стан перерви з maintenance_state()', () => {
  assert.deepEqual(maintenanceState([{ active: true, message: 'До 15:00', since: '2026-12-09T12:00:00Z', bypass: true }]),
    { active: true, message: 'До 15:00', since: '2026-12-09T12:00:00Z' });
  assert.deepEqual(maintenanceState([{ active: false, message: null, since: null }]), { active: false, message: '', since: null });
  assert.equal(maintenanceState(null), null);
  assert.equal(maintenanceState([]), null);
});

test('підпис перемикача і питання', () => {
  assert.match(maintenanceText({ active: false }), /Вимкнено/);
  assert.match(maintenanceText({ active: true, message: 'До 15:00' }), /«До 15:00»/);
  assert.ok(maintenanceText({ active: true, message: '' }).includes(MAINTENANCE_DEFAULT));
  assert.match(maintenanceOffQuestion(), /^Завершити технічну перерву\?/);
});
