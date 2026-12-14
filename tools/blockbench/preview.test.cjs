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
function load(nodes, parent) {
    for (const node of nodes.filter(n => n.uuid)) {
        const group = {...bb.groups.find(g => g.uuid === node.uuid), parent};
        const mesh = group.mesh = new THREE.Group();
        mesh.position.fromArray(group.origin).sub(new THREE.Vector3(...(parent?.origin || [0, 0, 0])));
        mesh.rotation.set(...(group.rotation || [0, 0, 0]).map(x => x * Math.PI / 180), 'ZYX');
        mesh.fix_position = mesh.position.clone();
        mesh.fix_rotation = mesh.rotation.clone();
        (parent?.mesh || model).add(mesh);
        groups.push(group);
        load(node.children, group);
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
const project = {model_3d: model, save_path: path};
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
plugin.onunload();
assert.deepEqual(toolbar.children, ['_']);
assert.deepEqual(toolbar.postload, [['roa_kettle_view', 1], ['roa_item_settings', 2]]);
assert.deepEqual(events, {});
assert.equal(view.render, render);
console.log('Passed 18 Kettle blend frames, overrides, fallback, draw cleanup and project isolation.');
