// Run with Node and the test-only dependencies listed in README.md.
const fs = require('node:fs');
const assert = require('node:assert/strict');
const THREE = require('three');
const {JSDOM} = require('jsdom');
const {window} = new JSDOM();
const {document, Option, Event} = window;
const path = 'src/main/resources/assets/roa/geo/item/weapons/kettle.bbmodel';
const bb = JSON.parse(fs.readFileSync(path));
const model = new THREE.Group();
const groups = [];
function load(nodes, parent, source = bb, scene = model) {
    for (const node of nodes.filter(n => n.uuid)) {
        const group = {...source.groups.find(g => g.uuid === node.uuid), parent};
        const mesh = group.mesh = new THREE.Group();
        mesh.position.fromArray(group.origin).sub(new THREE.Vector3(...(parent?.origin || [0, 0, 0])));
        mesh.rotation.set(...(group.rotation || [0, 0, 0]).map(x => x * Math.PI / 180), 'ZYX');
        mesh.fix_position = mesh.position.clone();
        mesh.fix_rotation = mesh.rotation.clone();
        (parent?.mesh || scene).add(mesh);
        groups.push(group);
        load(node.children, group, source, scene);
    }
}
load(bb.outliner);
const group = name => groups.find(g => g.name === name);
const socket = group('roa_aim').mesh;
const body = group('weaponbody').mesh;
const camera = new THREE.PerspectiveCamera(48, 16 / 9);
const controls = {target: new THREE.Vector3(), enabled: true, update() {}};
let panel, plugin, observed, interrupt;
const actions = {}, events = {};
function render() {
    model.updateMatrixWorld(true);
    observed = camera.matrixWorldInverse.clone().multiply(socket.matrixWorld);
    if (interrupt) throw Error('interrupted');
}
const view = {
    render, node: document.createElement('div'), canvas: {isConnected: true}, controls,
    camPers: camera, camOrtho: new THREE.OrthographicCamera(), isOrtho: true,
    setProjectionMode(value) { this.isOrtho = value; }, setLockedAngle() {}, resize() {},
    setFOV(fov) { camera.fov = fov; camera.updateProjectionMatrix(); }
};
// Sample authored keys at the start of each loop. Blockbench handles interpolation between keys.
for (const clip of bb.animations) {
    for (const track of Object.values(clip.animators)) {
        for (const key of track.keyframes || []) {
            if (key.time === 0) track[key.channel] = ['x','y','z'].map(k => Number(key.data_points[0][k]));
        }
        track.interpolate = channel => track[channel];
    }
}
const project = {model_3d: model, save_path: path, display_settings:bb.display};
const last = {};
const toolbar = {
    children: ['_', {id: 'roa_kettle_view', click() { assert.fail('Stale toolbar action'); }}, {id: 'roa_item_settings'}],
    remove(item, save) { assert.equal(save, false); this.children.splice(this.children.indexOf(item), 1); },
    update() {}
};
Object.assign(globalThis, {
    Toolbars: {animate: toolbar},
    THREE, document, Option, Group: {all: groups}, Project: project, isApp: true,
    Preview: {selected: view}, Animator: {open: true, _last_values: last}, Format: {id: 'azure_model'},
    Animation: {all: bb.animations, selected: {name: 'weapon.reload'}},
    Filesystem: {readFile([file], opts, cb) { cb([{content: fs.readFileSync(file, 'utf8')}]); }},
    Plugin: {register(id, p) { plugin = p; }},
    Panel: class {
        constructor(id, props) {
            panel = this;
            this.node = document.body.appendChild(document.createElement('div'));
            this.node.scrollIntoView = () => {};
            this.node.getClientRects = () => this.slot === 'hidden' ? [] : [{}];
            Object.assign(this, props);
        }
        getContainerPanel() { return this; }
        moveTo(slot) { this.slot = slot; }
        fold(value) { this.folded = value; }
        selectTab(tab) { assert.equal(tab, this); }
        moveToFront() {}
        delete() { this.node.remove(); }
    },
    Action: class {
        constructor(id, props) { this.id = id; actions[id] = this; Object.assign(this, props); }
        pushToolbar(bar, index) { bar.children.splice(index, 0, this); }
        setIcon() {} delete() {}
    },
    MenuBar: {addAction() {}}, updateInterfacePanels() {},
    Blockbench: {on(id, fn) { events[id] = fn; }, removeListener(id) { delete events[id]; }}
});
require('./roa_kettle_view.js');
plugin.onload();
assert.equal(toolbar.children[1], actions.roa_kettle_view);
assert.equal(toolbar.children[2], actions.roa_item_settings);
const toggle = toolbar.children[1].click;
const field = name => panel.node.querySelector('[name="' + name + '"]');
function set(name, value) {
    const el = field(name);
    el.value = value;
    el.dispatchEvent(new Event(el.tagName === 'SELECT' ? 'change' : 'input'));
}
const status = () => panel.node.querySelector('.status').textContent;
const near = (a,b) => assert.ok(Math.abs(a-b) < .00002, a + ' != ' + b);
body.rotation.z = .87;
body.position.y = 14;
model.updateMatrixWorld(true);
const before = groups.map(g => g.mesh.matrixWorld.clone());
toggle();
assert.ok(panel.condition());
panel.folded = true;
panel.slot = 'hidden';
actions.roa_show_preview_panel.click();
assert.ok(panel.condition() && !panel.folded && panel.slot === 'right_bar');
assert.equal(camera.fov, 70);
assert.equal(field('mode').value, 'clip');
const profileAction = name => panel.node.querySelector('.profile-' + name);
let exported, imported;
Blockbench.export = data => { exported = JSON.parse(data.content); };
Blockbench.import = (options, cb) => cb([{content:JSON.stringify(imported)}]);
const original = JSON.parse(fs.readFileSync('src/main/resources/assets/roa/ctrlmotion/rigs/kettle.json'));
assert.equal(profileAction('status').textContent, 'kettle.json');
profileAction('export').click();
assert.deepEqual(exported, original);
const cue = key => panel.node.querySelector('.cue-' + key);
const cues = panel.node.querySelector('.cues');
globalThis.Timeline = {time:.825, pause() {}, setTime(t) { this.time = t; }};
let previews = 0;
Animator.preview = () => { previews++; };
cues.open = true;
view.render();
set('cueAlias', 'sample');
set('cueBone', 'weaponbody');
cue('bind').click();
assert.equal(field('cueSocket').value, 'sample');
view.render();
const axisGuide = view.node.querySelector('.roa-cue-axes');
assert.equal(axisGuide.style.display, 'block');
const markerY = () => axisGuide.querySelector('circle').getAttribute('cy');
const firstY = markerY();
body.position.y++;
view.render();
assert.notEqual(markerY(), firstY);
body.position.y--;
set('cueName', 'accent');
cue('add').click();
cue('add').click();
assert.match(cue('status').textContent, /duplicate marker/);
cue('unbind').click();
assert.match(cue('status').textContent, /Remove markers/);
profileAction('export').click();
assert.equal(exported.sockets.sample, 'weaponbody');
assert.deepEqual(exported.markers.at(-1), {clip:'weapon.reload', time:.825, name:'accent', socket:'sample'});
Timeline.time = .1;
view.render();
assert.match(cue('time').textContent, /bottle_release at 0\.8s/);
Timeline.time = .81;
view.render();
assert.match(cue('time').textContent, /accent/);
set('cueList', '1');
cue('jump').click();
assert.equal(Timeline.time, .825);
assert.equal(previews, 1);
cue('delete').click();
cue('unbind').click();
view.render();
assert.equal(axisGuide.style.display, 'none');
profileAction('export').click();
assert.deepEqual(exported, original);
Animation.selected.name = 'weapon.sprinting';
view.render();
assert.equal(field('cueList').options.length, 2);
Animation.selected.name = 'weapon.reload';
cues.open = false;
delete globalThis.Timeline;
delete Animator.preview;
for (const bad of [{time:-1}, {time:4}, {socket:'absent'}, {clip:'unknown'}]) {
    imported = structuredClone(original);
    Object.assign(imported.markers.find(m => m.name === 'action_start'), bad);
    profileAction('import').click();
    assert.match(profileAction('status').textContent, /marker/);
}
imported = structuredClone(original);
imported.layers[0].clip = 'absent';
profileAction('import').click();
assert.match(profileAction('status').textContent, /absent/);
profileAction('export').click();
assert.deepEqual(exported, original);
imported.layers[0].clip = 'weapon.sprinting';
imported.layers[0].mask = ['trigger'];
imported.hands.left = {target:'roa_aim', arm:'leftArm', wrist:[0,2,0], strength:.25};
profileAction('import').click();
assert.equal(field('hand_strength').value, '0.25');
set('hand_strength', .75);
set('host', 'roa_aim');
set('mode', 'blend');
view.render();
assert.equal(camera.quaternion.w, 1);
profileAction('edit').click();
const edited = JSON.parse(profileAction('json').value);
assert.equal(edited.aim_socket.bone, 'roa_aim');
assert.equal(edited.hands.left.strength, .75);
edited.layers[0].mask = ['roa_camera'];
edited.transitions.action = {seconds:.14, curve:'linear', enter:{seconds:.08}, exit:{curve:'smoothstep'}};
edited.transitions.sprint = {enter:{seconds:.16}};
for (const bad of [{seconds:.21}, {}, {curve:'quad'}, {seconds:-1}]) {
    const invalid = structuredClone(edited);
    invalid.transitions.action.exit = bad;
    profileAction('json').value = JSON.stringify(invalid);
    profileAction('apply').click();
    assert.match(profileAction('status').textContent, /action.exit/);
}
profileAction('json').value = JSON.stringify(edited);
profileAction('apply').click();
assert.ok(camera.quaternion.angleTo(new THREE.Quaternion()) > .0001);
profileAction('export').click();
assert.deepEqual(exported, edited);
panel.node.querySelector('.reset').click();
view.render();
const clip = observed.clone();
actions.roa_kettle_motion.click();
actions.roa_kettle_guides.click();
field('gizmo').click();
panel.node.querySelector('.presets').lastElementChild.click();
assert.equal(field('mode').value, 'blend');
set('host_forward_0', .2);
set('host_eye_offset_1', 1);
set('host_eye_offset_2', .5);
const frames = [];
for (const aim of [0, .5, 1]) {
    set('aim', aim);
    for (const sprint of [0, .5, 1]) {
        set('sprint', sprint);
        for (const oriented of [false, true]) {
            set('host', oriented ? 'roa_aim' : '');
            view.render();
            near(camera.fov, 70 - 14 * aim);
            frames.push(observed.toArray());
            if (aim === 1) {
                const eye = new THREE.Vector3(0, oriented ? 1 : 0, oriented ? .5 : 0).applyMatrix4(observed);
                near(eye.x, 0);
                near(eye.y, 0);
                if (oriented) near(new THREE.Vector3(.2,0,-1).transformDirection(observed).z, -1);
                near(parseFloat(view.node.querySelector('svg circle:last-child').getAttribute('cx')), 50);
            }
            groups.forEach((g, i) => assert.ok(g.mesh.matrixWorld.equals(before[i]) && g.mesh.matrixAutoUpdate));
            assert.equal(Animator._last_values, last);
        }
    }
}
// Frame-zero socket translations in model pixels, sampled with GunAnimationLayers,
// AzureLib 3.2.11 and MotionItemRenderer against Kettle's exported item and clip data.
function checkPivot(aim, sprint, oriented, xyz) {
    const frame = frames[(aim * 6 + sprint * 2) * 2 + Number(oriented)];
    xyz.forEach((value, i) => near(frame[12 + i], value));
}
checkPivot(0, 1, false, [11.8760605, -3.4404812, -13.48583]);
checkPivot(.5, .5, false, [2.6456497, -.42439294, -17.85431]);
checkPivot(.5, .5, true, [2.611693, -.97094834, -18.123732]);
checkPivot(1, 0, true, [-.09806061, -1.0000004, -19.490294]);
if (process.argv[2]) {
    const reference = fs.readFileSync(process.argv[2], 'utf8').split(/\r?\n/).filter(s => s.startsWith('FRAME '));
    assert.equal(reference.length, frames.length);
    reference.forEach((line, i) => JSON.parse(line.slice(line.indexOf('['))).forEach((n, j) => near(frames[i][j], n)));
}
// A temporary target in the mixed pose should project to the same point as
// its socket even after display, camera motion and full positional alignment.
view.width = 800;
view.height = 450;
set('host', '');
set('hand_target', 'roa_aim');
field('handGuides').click();
view.render();
const projectedWrist = view.node.querySelector('.roa-hand-left circle');
assert.equal(projectedWrist.style.display, '');
near(+projectedWrist.getAttribute('cx'), 400);
near(+projectedWrist.getAttribute('cy'), 225);
groups.forEach((g, i) => assert.ok(g.mesh.matrixWorld.equals(before[i]) && g.mesh.matrixAutoUpdate));
set('host', 'roa_aim');
set('optic', 'weaponbody');
view.render();
assert.match(status(), /optic · weaponbody/);
set('optic_forward_2', 0);
view.render();
assert.match(status(), /host · roa_aim.*Invalid optic/);
set('host_up_1', 0);
view.render();
assert.match(status(), /pivot · roa_aim/);
group('roa_aim').name = 'renamed';
view.render();
assert.match(status(), /authored pose/);
group('renamed').name = 'roa_aim';
interrupt = true;
assert.throws(() => view.render(), /interrupted/);
interrupt = false;
groups.forEach((g, i) => assert.ok(g.mesh.matrixWorld.equals(before[i])));
set('mode', 'clip');
view.render();
assert.ok(observed.equals(clip));
events.unselect_project();
assert.ok(!panel.condition() && view.isOrtho && controls.enabled && view.render === render);
assert.equal(camera.fov, 48);
assert.equal(view.node.children.length, 0);
globalThis.Project = {model_3d: model};
toggle();
assert.equal(field('host').value, '');
assert.equal(field('motion').checked, true);
toggle();
globalThis.Project = project;
toggle();
assert.equal(field('motion').checked, false);
assert.equal(field('host').value, 'roa_aim');
panel.node.querySelector('.reset').click();
assert.equal(field('host').value, '');
panel.node.querySelector('.presets').children[1].click();
view.render();
assert.ok(camera.quaternion.angleTo(new THREE.Quaternion()) > .0001);
set('strength', 0);
view.render();
assert.equal(camera.quaternion.w, 1);
set('aim', .5);
set('zoom', .6);
view.render();
near(camera.fov, 56);
Animation.all = bb.animations.filter(a => a.name !== 'weapon.sprinting');
view.render();
assert.match(status(), /Missing weapon.sprinting/);
// Use the real one-piece Rattler hierarchy, then the same segmented arm as HandFittingCheck.
toggle();
const originalGroups = groups.splice(0);
const rattler = JSON.parse(fs.readFileSync(path.replace('kettle', 'rattler')));
const rig = new THREE.Group();
globalThis.Project = {model_3d: rig, save_path:path.replace('kettle','rattler')};
Animation.all = rattler.animations;
function add(name, parent, ...position) {
    const mesh = new THREE.Group();
    const g = {name, mesh, parent, uuid: name};
    (parent?.mesh || rig).add(mesh);
    mesh.rotation.order = 'ZYX';
    mesh.position.set(...position);
    mesh.fix_position = mesh.position.clone();
    mesh.fix_rotation = mesh.rotation.clone();
    groups.push(g);
    return g;
}
function loadRattler(nodes, parent) {
    for (const n of nodes.filter(n => n.uuid)) {
        const data = rattler.groups.find(g => g.uuid === n.uuid);
        const position = data.origin.map((x, i) => x - (parent?.origin[i] || 0));
        const g = add(data.name, parent, ...position);
        g.origin = data.origin;
        loadRattler(n.children, g);
    }
}
loadRattler(rattler.outliner);
const onePiece = group('leftArm').mesh;
onePiece.position.add(new THREE.Vector3(2.35031, -2.78949, -15.8518));
onePiece.rotation.set(...[-98.61775,34.05444,164.85629].map(d => d * Math.PI / 180), 'ZYX');
const carrier = group('weapon').mesh;
const handStatus = () => panel.node.querySelector('.hand-status').textContent;
let drawn;
view.render = () => {
    drawn = onePiece.matrix.clone();
    if (interrupt) throw Error('interrupted');
};
Animation.selected = {name: 'weapon.idle'};
toggle();
assert.equal(profileAction('status').textContent, 'rattler.json');
assert.ok(panel.node.querySelector('.reload').disabled && panel.node.querySelector('.draw').disabled);
assert.ok(!panel.node.querySelector('.fire').disabled);
profileAction('export').click();
assert.deepEqual(exported, JSON.parse(fs.readFileSync('src/main/resources/assets/roa/ctrlmotion/rigs/rattler.json')));
panel.node.querySelector('.hands').open = true;
field('handGuides').click();
view.render();
assert.match(handStatus(), /100% fit · 0.00 px/);
const leftGuide = view.node.querySelector('.roa-hand-left');
assert.equal(leftGuide.style.display, 'block');
assert.ok(leftGuide.querySelector('path:nth-child(4)').getAttribute('d').startsWith('M'));
const initial = onePiece.matrix.clone();
carrier.position.x = 2;
for (const strength of [0, .5, 1]) {
    set('handFit', strength);
    view.render();
    near(drawn.elements[12], initial.elements[12] + strength * 2);
    assert.ok(onePiece.matrix.equals(initial));
}
for (const name of ['weapon.reload', 'weapon.reload.3round', 'weapon.unholster']) {
    Animation.selected = {name, length: 1};
    globalThis.Timeline = {time: .1};
    view.render();
    assert.ok(drawn.equals(initial));
}
Timeline.time = .95;
view.render();
near(drawn.elements[12], initial.elements[12] + 1);
Animation.selected = {name:'weapon.idle'};
set('hand_target', 'leftArm');
view.render();
assert.match(handStatus(), /outside/);
assert.ok(drawn.equals(initial));
set('hand_wrist_0', '');
view.render();
assert.match(handStatus(), /Check wrist/);
assert.equal(leftGuide.style.display, 'none');
set('hand_wrist_0', 0);
set('hand_target', '');
view.render();
panel.node.querySelector('.hand-fields button').click();
set('hand_point_0', Number(field('hand_point_0').value) + 1);
view.render();
near(drawn.elements[12], initial.elements[12] + 1);
set('side', 'right');
view.render();
assert.match(handStatus(), /No target/);
set('side', 'left');
assert.equal(field('hand_target').value, '@preview');
exported = null;
profileAction('export').click();
assert.equal(exported, null);
assert.match(profileAction('status').textContent, /preview point/);
interrupt = true;
assert.throws(() => view.render(), /interrupted/);
interrupt = false;
assert.ok(onePiece.matrix.equals(initial) && onePiece.matrixAutoUpdate);
toggle();

groups.length = 0;
const testModel = new THREE.Group();
globalThis.Project = {model_3d: testModel};
const root = add('transform', null, 0, 0, 0);
testModel.add(root.mesh);
const upper = add('leftUpperArm', root, 0, 6, 0);
const forearm = add('leftForearm', upper, 0, -6, 0);
const moving = add('carrier', root, 0, 1, 0);
const target = add('roa_left_hand', moving, 4, -2, -3);
root.mesh.rotation.set(.25, -.4, .1, 'ZYX');
let tip, joint;
view.render = () => {
    tip = new THREE.Vector3(0, -6, 0).applyMatrix4(forearm.mesh.matrixWorld).applyMatrix4(testModel.matrixWorld.clone().invert());
    joint = new THREE.Vector3().setFromMatrixPosition(forearm.mesh.matrixWorld).applyMatrix4(testModel.matrixWorld.clone().invert());
};
toggle();
panel.node.querySelector('.hands').open = true;
field('handGuides').click();
assert.equal(field('hand_mode').value, 'ik');
[-8, 1, -1].forEach((v,i) => set('hand_pole_' + i, v));
// Model-space wrist coordinates sampled from AzureLib 3.2.11 via HandFittingCheck.
for (const [weight, expected] of [
    [0, [1.155553, -5.726721, -1.367245]],
    [.5, [1.909542, -2.066138, -6.001275]],
    [1, [2.941306, .578537, -4.137433]]
]) {
    moving.mesh.rotation.set(.1, weight * .6, -.2, 'ZYX');
    set('handFit', weight);
    view.render();
    assert.ok(tip.distanceTo(new THREE.Vector3(...expected)) < .01, 'IK at ' + weight + ' got ' + tip.toArray());
    assert.ok(upper.mesh.matrixAutoUpdate && forearm.mesh.matrixAutoUpdate);
    assert.equal(upper.mesh.rotation.x, 0);
}
const full = tip.clone(), bent = joint.clone();
const eye = camera.position.clone();
field('orbit').click();
view.render();
assert.match(status(), /Orbit rig/);
assert.ok(controls.enabled && !controls.unlinked);
assert.ok(tip.distanceTo(full) < .001);
const wristGuide = view.node.querySelector('.roa-hand-left circle');
const projected = tip.clone().project(camera);
near(+wristGuide.getAttribute('cx'), (1 + projected.x) * 400);
near(+wristGuide.getAttribute('cy'), (1 - projected.y) * 225);
camera.position.x += 3;
const orbitEye = camera.position.clone();
field('orbit').click();
view.render();
assert.ok(camera.position.equals(eye) && !controls.enabled && controls.unlinked);
field('orbit').click();
view.render();
assert.ok(camera.position.equals(orbitEye));
field('orbit').click();
set('hand_pole_0', 8);
view.render();
assert.ok(tip.distanceTo(full) < .001 && joint.distanceTo(bent) > 1);
moving.mesh.position.x = 80;
view.render();
assert.match(handStatus(), /Out of reach/);
const shoulder = new THREE.Vector3(0,6,0).applyEuler(root.mesh.rotation);
assert.ok(Math.abs(tip.distanceTo(shoulder) - 12) < .01);
set('hand_upper', 'carrier');
view.render();
assert.match(handStatus(), /descend/);
set('hand_upper', 'leftUpperArm');
target.name = 'gone';
view.render();
assert.match(handStatus(), /No target/);
field('orbit').click();
panel.node.querySelector('.reset').click();
view.render();
assert.ok(!field('orbit').checked && !controls.enabled && camera.position.equals(eye));
toggle();
// Drive the actual Ferro rig with a deterministic preview clock. Like Blockbench,
// the linear sampler reads Timeline.time rather than receiving a time argument.
const realClock = globalThis.performance;
let now = 0;
globalThis.performance = {now: () => now};
globalThis.Timeline = {time: .37};
const ferroPath = path.replace('kettle', 'ferro');
const ferro = JSON.parse(fs.readFileSync(ferroPath));
const scene = new THREE.Group();
groups.length = 0;
load(ferro.outliner, undefined, ferro, scene);
globalThis.Project = {model_3d:scene, save_path:ferroPath, display_settings:ferro.display};
Animation.all = ferro.animations;
const selected = Animation.selected = ferro.animations.find(a => a.name === 'weapon.reload');
for (const a of Animation.all) {
    for (const track of Object.values(a.animators)) {
        for (const k of track.keyframes || []) (track[k.channel] ??= []).push(k);
        track.interpolate = channel => {
            const keys = track[channel], t = Timeline.time;
            const b = keys.find(k => k.time >= t) || keys.at(-1);
            const a = keys.findLast(k => k.time <= t) || b;
            const f = a === b ? 0 : (t - a.time) / (b.time - a.time);
            return ['x','y','z'].map(axis => (1-f)*a.data_points[0][axis] + f*b.data_points[0][axis]);
        };
    }
}
const sourceKeys = JSON.stringify(Animation.all);
const control = name => panel.node.querySelector('.actions .' + name);
const step = ms => { now += ms; view.render(); assert.equal(Timeline.time, .37); };
let muzzle, barrel, gunAngle;
view.render = () => {
    muzzle = group('roa_muzzle').mesh.matrixWorld.clone().premultiply(camera.matrixWorldInverse);
    barrel = group('frontbarrel').mesh.matrix.elements[6];
    gunAngle = group('weapon').mesh.matrix.elements[6];
};
toggle();
assert.equal(profileAction('status').textContent, 'ferro.json');
// Ferro's idle keys already place the gun in the right hand. Reloading the
// preview must not add a second hip offset from the static item display.
Timeline.time = 0;
Animation.selected = Animation.all.find(a => a.name === 'weapon.idle');
const parentMesh = group('parent').mesh;
const idleTrack = Animation.selected.animators[group('parent').uuid];
parentMesh.position.copy(parentMesh.fix_position).add(new THREE.Vector3(...idleTrack.interpolate('position')));
parentMesh.rotation.set(...idleTrack.interpolate('rotation').map(THREE.MathUtils.degToRad), 'ZYX');
view.render();
const idleMuzzle = muzzle.clone();
[3.59050, -5.17572, -31.31594].forEach((v, i) => near(idleMuzzle.elements[12 + i], v));
panel.node.querySelector('.presets').firstElementChild.click();
toggle();
toggle();
assert.equal(field('mode').value, 'blend');
muzzle.elements.forEach((v, i) => near(v, idleMuzzle.elements[i]));
// Unsaved Display edits must win over the sibling file. An omitted hand slot
// (Ferro) must stay at identity, while an explicit export gets its 8px back.
toggle();
Project.display_settings = {...ferro.display, firstperson_righthand:{translation:[0,2,0]}};
toggle();
view.render();
near(muzzle.elements[13], idleMuzzle.elements[13] + 2);
let dialog;
globalThis.Dialog = class { constructor(opts) { dialog = opts; } show() {} };
actions.roa_item_settings.click();
const override = {display:{firstperson_righthand:{translation:[0,-6,0]}}};
dialog.onConfirm({item:{content:JSON.stringify(override)}, raw:true, zoom:.8, strength:1});
view.render();
near(muzzle.elements[13], idleMuzzle.elements[13] + 2);
dialog.onConfirm({item:{content:JSON.stringify(override)}, raw:false, zoom:.8, strength:1});
view.render();
near(muzzle.elements[13], idleMuzzle.elements[13] - 6);
const ferroExport = fs.readFileSync('src/main/resources/assets/roa/models/item/ferro.json', 'utf8');
dialog.onConfirm({item:{content:ferroExport}, raw:true, zoom:.8, strength:1});
view.render();
near(muzzle.elements[13], idleMuzzle.elements[13]);
Project.display_settings = ferro.display;
dialog.onConfirm({automatic:true, zoom:.8, strength:1});
view.render();
near(muzzle.elements[13], idleMuzzle.elements[13]);
parentMesh.position.copy(parentMesh.fix_position);
parentMesh.rotation.copy(parentMesh.fix_rotation);
Animation.selected = selected;
Timeline.time = .37;
panel.node.querySelector('.presets').lastElementChild.click();
step(0);
const resting = muzzle.clone();
control('fire').click();
step(55);
near(camera.fov, 56);
assert.ok(gunAngle > .25);
const combined = muzzle.clone(), combinedPitch = camera.rotation.x;
control('pause').click();
step(500);
assert.ok(muzzle.equals(combined));
field('procedural').click();
step(0);
assert.ok(!muzzle.equals(combined));
near(combinedPitch - camera.rotation.x, Math.PI/180); // 2 degrees reduced by full ADS
field('procedural').click();
field('authored').click();
step(0);
near(camera.rotation.x, Math.PI/180);
near(gunAngle, 0);
assert.ok(!muzzle.equals(resting)); // socket fitting must not cancel item kick
set('gunKick', 0);
step(0);
muzzle.elements.forEach((value, i) => near(value, resting.elements[i])); // view turns with the player
set('actionTime', .355);
step(0);
near(camera.rotation.x, Math.PI/360);
control('stop').click();
set('aim', .5);
set('speed', .5);
step(0);
const halfAimPitch = camera.rotation.x;
control('fire').click();
step(110);
near(camera.fov, 63);
near(camera.rotation.x - halfAimPitch, 1.5 * Math.PI/180);
control('stop').click();
set('speed', 1);
set('rpm', 600);
control('auto-fire').click();
step(155);
assert.ok(camera.rotation.x > 2.9 * Math.PI/180); // the first shot is still recovering
control('auto-fire').click();
step(700);
near(camera.rotation.x, halfAimPitch);
assert.ok(control('stop').disabled);
field('authored').click();
control('reload').click();
near(camera.fov, 63);
step(50);
near(camera.fov, 66.5);
step(850);
assert.ok(barrel < -.9);
near(camera.fov, 70);
step(1800);
near(camera.fov, 63);
profileAction('edit').click();
const originalFades = profileAction('json').value;
const directional = JSON.parse(originalFades);
directional.transitions.action = {curve:'linear', enter:{seconds:.16}, exit:{seconds:.08, curve:'smoothstep'}};
profileAction('json').value = JSON.stringify(directional);
profileAction('apply').click();
control('reload').click();
step(40);
near(camera.fov, 63 + 7 * .25);
set('actionTime', selected.length + .16 + .06);
step(0);
near(camera.fov, 63 + 7 * .15625);
control('stop').click();
profileAction('edit').click();
profileAction('json').value = originalFades;
profileAction('apply').click();
control('draw').click();
step(60);
assert.ok(!control('stop').disabled);
set('mode', 'clip');
step(0);
assert.ok(control('stop').disabled);
control('fire').click();
const fireTrack = Animation.all.find(a => a.name === 'weapon.fire').animators[group('weapon').uuid];
const sample = fireTrack.interpolate;
fireTrack.interpolate = () => { throw Error('bad key'); };
assert.throws(() => step(50), /bad key/);
fireTrack.interpolate = sample;
assert.equal(Timeline.time, .37);
assert.equal(Animator._last_values, last);
assert.ok(groups.every(g => g.mesh.matrixAutoUpdate));
assert.equal(Animation.selected, selected);
assert.equal(JSON.stringify(Animation.all), sourceKeys);
set('mode', 'clip');
Animation.selected = Animation.all.find(a => a.name === 'weapon.aim');
control('fire').click();
step(100);
near(camera.fov, 56);
assert.equal(field('aim').value, '1');
profileAction('export').click();
assert.deepEqual(exported, JSON.parse(fs.readFileSync('src/main/resources/assets/roa/ctrlmotion/rigs/ferro.json')));
toggle();
globalThis.performance = realClock;
delete globalThis.Timeline;
groups.splice(0, groups.length, ...originalGroups);
globalThis.Project = project;
view.render = render;
Animation.all = bb.animations;
toggle();
plugin.onunload();
assert.deepEqual(toolbar.children, ['_']);
assert.deepEqual(toolbar.postload, [['roa_kettle_view', 1], ['roa_item_settings', 2]]);
assert.deepEqual(events, {});
assert.equal(view.render, render);
console.log('Passed socket and marker editing, profile roundtrip, masks, 18 Kettle blend frames, overrides, cleanup, project isolation, Rattler hands, IK, orbit, Ferro actions, recoil, ADS and automatic fire.');
