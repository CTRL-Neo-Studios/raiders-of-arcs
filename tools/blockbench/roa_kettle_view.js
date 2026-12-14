// Load from File in Blockbench. Affects one viewport, never the model or export.
(() => {
    let action, motionAction, guidesAction, settingsAction, panelAction, session, panel;
    const overrides = new WeakMap();

    const defaults = {forward: [0, 0, -1], up: [0, 1, 0], eye_offset: [0, 0, 0]};
    function options(project) {
        if (!overrides.has(project)) {
            const binding = () => ({bone: '', ...structuredClone(defaults)});
            overrides.set(project, {
                mode: 'clip', aim: 0, sprint: 0, zoom: .8, strength: 1,
                motion: true, guides: true, gizmo: false, pivot: 'roa_aim',
                host: binding(), optic: binding()
            });
        }
        return overrides.get(project);
    }

    // A native dockable panel. Keep controls out of the viewport and the project file.
    function mountControls(state) {
        const o = state.options;
        const form = document.createElement('div');
        form.className = 'roa_preview';
        form.innerHTML = `
            <style>
                .roa_preview {padding: 6px 10px 12px; overflow: auto; min-height:0; width:100%}
                .roa_preview label {display:flex; align-items:center; gap:6px; min-height:26px; margin:2px 0}
                .roa_preview select, .roa_preview input[type=range] {min-width:0; flex:1; width:100%}
                .roa_preview select {appearance:auto; cursor:pointer}
                .roa_preview input[type=checkbox] {appearance:auto; min-width:16px; height:16px; accent-color:var(--color-accent)}
                .roa_preview input[type=checkbox]::before {content:none}
                .roa_preview select, .roa_preview input[type=number] {
                    background:var(--color-back); color:var(--color-text); border:1px solid var(--color-border);
                    border-radius:3px; padding:2px 4px; height:24px
                }
                .roa_preview input[type=number] {width:0; flex:1; min-width:0; text-align:center; -moz-appearance:textfield}
                .roa_preview input::-webkit-inner-spin-button {appearance:none}
                .roa_preview label span {width:54px; flex-shrink:0}
                .roa_preview output {font-variant-numeric:tabular-nums; text-align:right; width:38px}
                .roa_preview details {border-top:1px solid var(--color-border); margin-top:6px}
                .roa_preview summary {cursor:pointer; padding:5px 0; font-weight:600}
                .roa_preview button {min-width:0; flex:1; padding:0 4px}
                .roa_preview .row {display:flex; gap:6px; margin:4px 0; flex-wrap:wrap}
                .roa_preview .status {background:var(--color-back); border-left:2px solid var(--color-accent);
                    padding:5px 7px; margin:6px 0; overflow-wrap:anywhere; font-size:12px}
                .roa_preview [hidden] {display:none}
            </style>
            <label><span>Pose</span><select name="mode">
                <option value="clip">Selected clip</option><option value="blend">Blend layers</option>
            </select></label>
            <div class="weights"></div>
            <div class="row presets"><button>Idle</button><button>Sprint</button><button>Aim</button></div>
            <div class="status" role="status"></div>
            <label title="Red right, green up, blue forward. Gold pivot, white eye."><input type="checkbox" name="gizmo"> Show socket axes</label>
            <label><span>Pivot</span><select name="pivot"></select></label>
            <details class="host"><summary>Host socket</summary></details>
            <details class="optic"><summary>Optic override</summary></details>
            <details class="camera"><summary>Camera &amp; framing</summary>
                <div class="row"><label><input type="checkbox" name="motion"> Motion</label>
                <label><input type="checkbox" name="guides"> Guides</label></div>
            </details>
            <div class="row"><button class="settings">Settings</button><button class="reset">Reset preview</button></div>`;
        panel.node.replaceChildren(form);
        const find = selector => form.querySelector(selector);
        const field = name => find('[name="' + name + '"]');
        const setMode = () => {
            field('mode').value = o.mode;
            find('.weights').hidden = o.mode !== 'blend';
        };
        field('mode').onchange = event => { o.mode = event.target.value; setMode(); };
        setMode();
        function range(parent, key, label, min = 0) {
            const row = document.createElement('label');
            row.innerHTML = '<span>' + label + '</span><input name="' + key +
                '" type="range" min="' + min + '" max="1" step="0.01"><output></output>';
            find(parent).append(row);
            const input = field(key);
            input.oninput = () => {
                o[key] = input.valueAsNumber;
                row.lastElementChild.textContent = Math.round(o[key] * 100) + '%';
            };
            input.value = o[key];
            input.oninput();
        }
        range('.weights', 'aim', 'ADS');
        range('.weights', 'sprint', 'Sprint');
        range('.camera', 'zoom', 'FOV', .1);
        field('zoom').title = 'Field of view at full aim, as a percentage of 70°';
        range('.camera', 'strength', 'Strength');
        for (const button of find('.presets').children) {
            button.onclick = () => {
                o.mode = 'blend';
                setMode();
                for (const key of ['aim', 'sprint']) {
                    field(key).value = button.textContent.toLowerCase() === key ? 1 : 0;
                    field(key).oninput();
                }
            };
        }
        for (const key of ['motion', 'guides', 'gizmo']) {
            field(key).checked = o[key];
            field(key).onchange = () => {
                o[key] = field(key).checked;
                motionAction.setIcon(o.motion ? 'motion_photos_on' : 'motion_photos_off');
            };
        }
        motionAction.setIcon(o.motion ? 'motion_photos_on' : 'motion_photos_off');
        field('pivot').onchange = () => o.pivot = field('pivot').value;
        for (const key of ['host', 'optic']) {
            const section = find('.' + key);
            const binding = o[key];
            section.insertAdjacentHTML('beforeend', '<label><span>Bone</span><select name="' + key +
                '"></select></label><div class="row" style="padding-left:60px;text-align:center">' +
                '<b style="flex:1;color:#ff7272">X</b><b style="flex:1;color:#80e99d">Y</b><b style="flex:1;color:#6eb4ff">Z</b></div>');
            field(key).onchange = () => binding.bone = field(key).value;
            for (const [prop, title] of [['eye_offset','Eye (px)'], ['forward','Forward'], ['up','Up']]) {
                const row = document.createElement('label');
                row.innerHTML = '<span>' + title + '</span>';
                section.append(row);
                binding[prop].forEach((value, i) => {
                    const input = document.createElement('input');
                    input.type = 'number';
                    input.name = key + '_' + prop + '_' + i;
                    input.title = title + ' ' + 'XYZ'[i];
                    input.setAttribute('aria-label', input.title);
                    input.step = '.01';
                    input.value = value;
                    input.oninput = () => binding[prop][i] = input.valueAsNumber;
                    row.append(input);
                });
            }
        }
        state.status = find('.status');
        let lastNames;
        state.refreshBones = groups => {
            const names = [...groups.keys()];
            const signature = JSON.stringify(names);
            if (signature === lastNames) return;
            lastNames = signature;
            for (const key of ['pivot', 'host', 'optic']) {
                const selected = key === 'pivot' ? o.pivot : o[key].bone;
                const select = field(key);
                select.replaceChildren(new Option('None', ''));
                for (const name of names) select.add(new Option(name, name));
                if (selected && !groups.has(selected)) select.add(new Option(selected + ' (missing)', selected));
                select.value = selected;
            }
        };
        find('.settings').onclick = settings;
        find('.reset').onclick = () => {
            const display = o.display;
            overrides.delete(Project);
            state.options = options(Project);
            state.options.display = display;
            mountControls(state);
        };
    }

    function itemDisplay() {
        const custom = overrides.get(Project)?.display;
        if (custom) return custom;
        // Desktop reads the sibling Minecraft item model once per toggle.
        // Unsaved and web projects can use Display or explicitly choose a JSON.
        const path = (Project.save_path || '').replace(/\\/g, '/');
        const match = path.match(/^(.*)\/geo\/item\/weapons\/([^/]+)\.bbmodel$/i);
        if (match && typeof Filesystem !== 'undefined' && isApp) {
            let display;
            Filesystem.readFile([match[1] + '/models/item/' + match[2] + '.json'], {errorbox:false}, files => {
                try {
                    display = JSON.parse(files[0].content).display?.firstperson_righthand;
                } catch {
                    Blockbench.showQuickMessage('Could not read the item model. Using Display settings.');
                }
            });
            if (display) return display;
        }
        return Project.display_settings?.firstperson_righthand || {};
    }

    function settings() {
        const project = Project;
        const current = options(project);
        new Dialog({
            id: 'roa_item_preview',
            title: 'RoA First Person Settings',
            form: {
                item: {label: 'Item model override', type: 'file', extensions: ['json'], readtype: 'text', return_as: 'file'},
                automatic: {label: 'Clear previous override', type: 'checkbox', value: false},
                zoom: {label: 'Aim FOV multiplier', type: 'number', min: .1, max: 1, step: .01, value: current.zoom ?? .8},
                strength: {label: 'Camera motion', type: 'range', min: 0, max: 1, step: .01, value: current.strength ?? 1}
            },
            onConfirm({item, automatic, zoom, strength}) {
                let display = automatic ? undefined : current.display;
                if (item) {
                    try {
                        display = JSON.parse(item.content).display?.firstperson_righthand;
                        if (!display) throw Error();
                    } catch {
                        Blockbench.showQuickMessage('Choose an item JSON with display.firstperson_righthand.');
                        return false;
                    }
                }
                Object.assign(current, {display, zoom, strength});
                if (session && Project === project) {
                    session.display = displayMatrix(session.view.camPers);
                    mountControls(session);
                }
            }
        }).show();
    }

    function displayMatrix(camera) {
        const {rotation = [0, 0, 0], translation = [0, 0, 0], scale = [1, 1, 1]} = itemDisplay();
        const offset = new THREE.Vector3(.56, -.52, -.72).multiplyScalar(16)
            .add(new THREE.Vector3(...translation)).add(camera.position);
        return new THREE.Matrix4()
            .makeRotationFromEuler(new THREE.Euler(...rotation.map(d => d * Math.PI / 180), 'XYZ'))
            .setPosition(offset)
            .scale(new THREE.Vector3(...scale))
            .multiply(new THREE.Matrix4().makeTranslation(0, -8, 0)); // AzureLib useNewOffset
    }

    function element(parent, css) {
        const node = document.createElement('div');
        node.style.cssText = 'position:absolute;pointer-events:none;' + css;
        parent.appendChild(node);
        return node;
    }

    function framing(view) {
        const overlay = element(view.node, 'inset:0;overflow:hidden;z-index:1;');
        element(overlay, 'left:50%;top:50%;transform:translate(-50%,-50%);' +
            'width:4px;height:4px;border-radius:50%;background:white;box-shadow:0 0 2px black;');
        const frame = element(overlay, 'inset:0;filter:drop-shadow(0 1px 1px #0009);');
        const marks = [];
        for (const x of [-1, 1]) {
            for (const y of [-1, 1]) {
                const horizontal = x < 0 ? 'left' : 'right';
                const vertical = y < 0 ? 'bottom' : 'top';
                element(frame, horizontal + ':5%;' + vertical + ':7%;width:22px;height:22px;' +
                    'border-' + horizontal + ':2px solid #ffffffc0;border-' + vertical + ':2px solid #ffffffc0;');
                const plus = element(frame, 'width:15px;height:15px;transform:translate(-50%,-50%);');
                element(plus, 'background:#ffc481;left:7px;width:1px;height:15px;');
                element(plus, 'background:#ffc481;top:7px;width:15px;height:1px;');
                marks.push({x, y, plus, point: new THREE.Vector3()});
            }
        }
        return {overlay, frame, marks};
    }

    function updateCamera({view, overlay, frame, marks, options}, rotation, aim) {
        const {zoom, strength, motion, guides} = options;
        // Fixed-ratio previews can be letterboxed inside the viewport node.
        if (view.width && view.height) {
            overlay.style.width = view.width + 'px';
            overlay.style.height = view.height + 'px';
            overlay.style.margin = 'auto';
        }
        const fov = 70 * (1 + aim * (zoom - 1));
        if (view.camPers.fov !== fov) view.setFOV(fov);

        // Read Blockbench's evaluated pose, including scrubbing, easing and blending.
        const camera = view.camPers;
        if (motion && rotation) camera.rotation.set(rotation.x * strength, rotation.y * strength, rotation.z * strength, 'YXZ');
        else camera.rotation.set(0, 0, 0, 'YXZ');
        camera.updateMatrixWorld();
        view.controls.target.set(0, 0, -16).applyQuaternion(camera.quaternion).add(camera.position);

        frame.style.display = guides ? 'block' : 'none';
        if (!guides) return;
        // White corners stay screen-fixed. Project the amber registration marks
        // through the camera so its motion is visible even on a blank background.
        const halfHeight = Math.tan(fov * Math.PI / 360);
        for (const {x, y, plus, point} of marks) {
            point.set(x * .80 * halfHeight * camera.aspect, y * .73 * halfHeight, -1)
                .add(camera.position).project(camera);
            plus.style.left = (50 + 50 * point.x) + '%';
            plus.style.top = (50 - 50 * point.y) + '%';
        }
    }

    // Use existing animators only. getBoneAnimator() would create tracks in the project.
    // Blockbench's interpolate() reads animation.time, including per-clip loop wrapping.
    function blendLayers(state, changed, notes) {
        const o = state.options;
        const layers = [];
        for (const [name, weight] of [['weapon.idle', 1], ['weapon.sprinting', o.sprint], ['weapon.aim', o.aim]]) {
            if (!weight) continue;
            const clip = Animation.all.find(a => a.name === name);
            if (clip) layers.push({clip, weight});
            else notes.push('Missing ' + name);
        }
        const last = Animator._last_values;
        let cameraRotation;
        try {
            for (const group of Group.all) {
                const mesh = group.mesh;
                if (!mesh?.fix_position || !mesh.fix_rotation) continue;
                const position = new THREE.Vector3(), angles = new THREE.Vector3(), scale = new THREE.Vector3(1, 1, 1);
                for (const {clip, weight} of layers) {
                    const track = clip.animators[group.uuid];
                    if (!track?.interpolate) continue;
                    Animator._last_values = {};
                    for (const [channel, out] of [['rotation', angles], ['position', position], ['scale', scale]]) {
                        if (!track[channel]?.length || track.muted?.[channel]) continue;
                        const sample = track.interpolate(channel);
                        if (!sample || !sample.every(Number.isFinite)) continue;
                        const value = new THREE.Vector3().fromArray(sample);
                        if (channel === 'rotation') {
                            if (sample.length === 4) {
                                const euler = new THREE.Euler().setFromQuaternion(
                                    new THREE.Quaternion().fromArray(sample), mesh.fix_rotation.order);
                                value.set(euler.x, euler.y, euler.z);
                            } else value.multiplyScalar(Math.PI / 180);
                        }
                        out.lerp(value, weight);
                    }
                }
                const rotation = mesh.fix_rotation.clone();
                rotation.x += angles.x;
                rotation.y += angles.y;
                rotation.z += angles.z;
                if (group.name === 'roa_camera') cameraRotation = rotation;
                changed.push({mesh, matrix: mesh.matrix.clone(), auto: mesh.matrixAutoUpdate});
                mesh.matrixAutoUpdate = false;
                mesh.matrix.compose(position.add(mesh.fix_position), new THREE.Quaternion().setFromEuler(rotation), scale);
            }
        } finally {
            Animator._last_values = last;
        }
        return cameraRotation;
    }

    function rigGroups() {
        const groups = new Map();
        for (const group of Group.all) {
            for (let parent = group; parent && parent !== 'root'; parent = parent.parent) {
                if (parent.name === 'transform') {
                    if (group.mesh) groups.set(group.name, group.mesh);
                    break;
                }
            }
        }
        return groups;
    }

    // Match CtrlMotion's view-space solve. Blockbench already measures in model pixels.
    function resolveSocket(groups, camera, o, notes) {
        for (const source of ['optic', 'host', 'pivot']) {
            const positional = source === 'pivot';
            const binding = positional ? defaults : o[source];
            const name = positional ? o.pivot : binding.bone;
            if (!name) continue;
            const mesh = groups.get(name);
            if (!mesh) {
                notes.push('Missing ' + name);
                continue;
            }
            const frame = new THREE.Matrix4().multiplyMatrices(camera.matrixWorldInverse, mesh.matrixWorld);
            const pivot = new THREE.Vector3().setFromMatrixPosition(frame);
            const anchor = new THREE.Vector3(...binding.eye_offset).applyMatrix4(frame);
            const forward = new THREE.Vector3(...binding.forward).transformDirection(frame);
            const up = new THREE.Vector3(...binding.up).transformDirection(frame);
            const valid = [anchor, forward, up].every(v => v.toArray().every(Number.isFinite))
                && forward.lengthSq() > 0 && up.lengthSq() > 0 && Math.abs(forward.dot(up)) < .999999;
            if (!valid && !positional) {
                notes.push('Invalid ' + source + ' axes or offset');
                continue;
            }
            if (!anchor.toArray().every(Number.isFinite)) continue;
            return {source, name, anchor, pivot, forward, up};
        }
    }

    function fitSocket(state, socket, weight) {
        const {anchor, pivot, forward, up, source} = socket;
        const correction = new THREE.Quaternion();
        if (source !== 'pivot') {
            const basis = new THREE.Matrix4().lookAt(new THREE.Vector3(), forward, up);
            correction.slerp(new THREE.Quaternion().setFromRotationMatrix(basis).invert(), weight);
        }
        const target = anchor.clone().lerp(new THREE.Vector3(0, 0, pivot.z), weight);
        const delta = target.sub(anchor.clone().applyQuaternion(correction));
        const shift = new THREE.Matrix4().makeRotationFromQuaternion(correction).setPosition(delta);
        const camera = state.view.camPers;
        state.model.matrix.premultiply(shift.premultiply(camera.matrixWorld).multiply(camera.matrixWorldInverse));
        state.model.updateMatrixWorld(true);
    }

    function socketOverlay(overlay) {
        const node = element(overlay, 'inset:0;filter:drop-shadow(0 1px 1px #000);');
        node.innerHTML = `<svg width="100%" height="100%" style="overflow:hidden">
            <line stroke="#ffe495" stroke-dasharray="3 3"/>
            <line stroke="#ff7272" stroke-width="2"/>
            <line stroke="#80e99d" stroke-width="2"/>
            <line stroke="#6eb4ff" stroke-width="2"/>
            <circle r="3" fill="#ffe495"/>
            <circle r="6" stroke="white" fill="none"/>
        </svg>`;
        node.style.display = 'none';
        return node;
    }

    function drawSocket(node, camera, socket) {
        node.style.display = 'none';
        if (!socket || socket.anchor.z >= -camera.near) return;
        const {pivot, anchor, up, forward} = socket;
        const project = point => {
            const p = point.clone().applyMatrix4(camera.projectionMatrix);
            return [(50 + 50 * p.x) + '%', (50 - 50 * p.y) + '%'];
        };
        const [offset, x, y, z, dot, eye] = node.firstChild.children;
        const [cx, cy] = project(anchor);
        const [px, py] = project(pivot);
        dot.setAttribute('cx', px);
        dot.setAttribute('cy', py);
        eye.setAttribute('cx', cx);
        eye.setAttribute('cy', cy);
        function line(el, point) {
            const [endX, endY] = project(point);
            el.setAttribute('x1', cx);
            el.setAttribute('y1', cy);
            el.setAttribute('x2', endX);
            el.setAttribute('y2', endY);
        }
        line(offset, pivot.z < -camera.near ? pivot : anchor);
        const length = -anchor.z * .13 * Math.tan(camera.fov * Math.PI / 360);
        const right = new THREE.Vector3().crossVectors(forward, up).normalize();
        line(x, anchor.clone().addScaledVector(right, length));
        line(y, anchor.clone().addScaledVector(up, length));
        line(z, anchor.clone().addScaledVector(forward, length));
        node.style.display = 'block';
    }

    function renderFirstPerson(...args) {
        const state = session;
        const {view, saved, model, display, previous, options: o} = state;
        const auto = model.matrixAutoUpdate;
        if (auto) model.updateMatrix();
        previous.copy(model.matrix);
        const changed = [], notes = [];
        try {
            const blend = o.mode === 'blend';
            const rotation = blend ? blendLayers(state, changed, notes)
                : Group.all.find(group => group.name === 'roa_camera')?.mesh?.rotation;
            const aim = blend ? o.aim : Number(['weapon.aim', 'weapon.aim_fire'].includes(Animation.selected?.name));
            updateCamera(state, rotation, aim);
            model.matrixAutoUpdate = false;
            model.matrix.premultiply(display);
            model.updateMatrixWorld(true);
            const groups = rigGroups();
            state.refreshBones(groups);
            const socket = resolveSocket(groups, view.camPers, o, notes);
            if (socket && aim) fitSocket(state, socket, aim);
            const label = socket ? socket.source + ' · ' + socket.name : 'authored pose';
            const status = ['Fit ' + (socket ? Math.round(aim * 100) : 0) + '% · ' + label, ...notes].join(' — ');
            if (state.status.textContent !== status) state.status.textContent = status;
            drawSocket(state.axes, view.camPers, o.gizmo && socket &&
                (aim ? resolveSocket(groups, view.camPers, o, []) : socket));
            return saved.render.apply(view, args);
        } finally {
            for (const {mesh, matrix, auto} of changed) {
                mesh.matrix.copy(matrix);
                mesh.matrixAutoUpdate = auto;
            }
            model.matrix.copy(previous);
            model.matrixAutoUpdate = auto;
            model.updateMatrixWorld(true);
        }
    }

    function checkView() {
        if (session && (session.view.isOrtho || !session.view.canvas.isConnected)) restore();
    }

    function showPanel() {
        if (!session) toggle();
        if (!session) return;
        const host = panel.getContainerPanel();
        if (host.slot === 'hidden') panel.moveTo('right_bar');
        const container = panel.getContainerPanel();
        container.selectTab(panel);
        if (container.folded) container.fold(false);
        updateInterfacePanels();
        if (!panel.node.getClientRects().length && !Blockbench.isMobile) {
            panel.moveTo('float');
            updateInterfacePanels();
        }
        panel.getContainerPanel().moveToFront();
        panel.node.scrollIntoView({block: 'nearest'});
        session.view.resize();
    }

    // Blockbench 5.2 drops hidden actions' toolbar back-references. After
    // reload a pinned button can still invoke the previous plugin closure,
    // while the overflow menu looks up the new action by ID.
    function refreshPins(unloading = false) {
        const actions = [action, motionAction, guidesAction, settingsAction, panelAction];
        for (const bar of Object.values(Toolbars)) {
            const pending = [];
            for (const [index, old] of [...bar.children].entries()) {
                const current = actions.find(item => item.id === old.id);
                if (!current || (!unloading && current === old)) continue;
                bar.remove(old, false);
                if (unloading) pending.push([current.id, index]);
                else if (!bar.children.includes(current)) current.pushToolbar(bar, index);
            }
            if (pending.length) {
                // Queue the same slots for Toolbar.update() after registration.
                // Don't save an intermediate layout with the user's pins removed.
                bar.update(true);
                (bar.postload ??= []).push(...pending);
            } else if (!unloading && bar.children.some(item => actions.includes(item))) {
                bar.update(true);
            }
        }
    }

    function restore() {
        if (!session) return;
        const {view, saved, overlay} = session;
        session = null;
        overlay.remove();
        panel.node.replaceChildren();
        updateInterfacePanels();
        view.render = saved.render;
        view.aspect_ratio = saved.ratio;
        view.setProjectionMode(saved.ortho);
        view.setLockedAngle(saved.angle);
        view.camPers.copy(saved.camera);
        view.camOrtho.position.copy(saved.orthoPosition);
        view.controls.target.copy(saved.target);
        view.controls.unlinked = saved.unlinked;
        view.controls.enabled = saved.enabled;
        view.resize();
        view.controls.update();
        action.setIcon('videocam');
    }

    function toggle() {
        if (session) return restore();
        const view = Preview.selected;
        if (!view || view.controls.unlinked) {
            Blockbench.showQuickMessage('Select a viewport without a linked camera.');
            return;
        }
        const saved = {
            render: view.render, ratio: view.aspect_ratio, ortho: view.isOrtho, angle: view.angle,
            camera: view.camPers.clone(), orthoPosition: view.camOrtho.position.clone(),
            target: view.controls.target.clone(), enabled: view.controls.enabled,
            unlinked: view.controls.unlinked
        };
        view.controls.enabled = false;
        view.controls.unlinked = true;
        view.aspect_ratio = 16 / 9;
        view.setProjectionMode(false);

        // Blockbench's first-person Display camera, facing straight down -Z.
        const camera = view.camPers;
        camera.position.set(0, 24, 32.4);
        const display = displayMatrix(camera);
        camera.near = 0.05 * 16;
        camera.zoom = 1;
        camera.updateProjectionMatrix();
        session = {view, saved, display, model: Project.model_3d, previous: new THREE.Matrix4(),
            options: options(Project), ...framing(view)};
        session.axes = socketOverlay(session.overlay);
        mountControls(session);
        updateInterfacePanels();
        view.resize();
        view.render = renderFirstPerson;
        action.setIcon('videocam_off');
        view.render();
    }

    Plugin.register('roa_kettle_view', {
        title: 'RoA First Person View',
        author: 'Raiders of ARCs',
        icon: 'videocam',
        description: 'Preview Minecraft hand poses, socket alignment, layer blends and camera animation in AzureLib projects.',
        version: '1.4.1',
        min_version: '5.2.0',
        variant: 'both',
        onload() {
            panel = new Panel('roa_preview', {
                name: 'RoA Preview', icon: 'tune', condition: () => !!session,
                resizable: true, min_height: 100,
                default_position: {slot: 'right_bar', height: 370, fixed_height: true, sidebar_index: 0}
            });
            panel.node.style.minHeight = '0';
            action = new Action('roa_kettle_view', {
                name: 'Toggle RoA First Person',
                description: 'Preview the current item or restore the previous view',
                icon: 'videocam',
                category: 'view',
                condition: () => Format?.id === 'azure_model' && Animator.open,
                click: toggle
            });
            MenuBar.addAction(action, 'view');
            panelAction = new Action('roa_show_preview_panel', {
                name: 'Show RoA Preview Panel', icon: 'view_sidebar', category: 'view',
                condition: action.condition, click: showPanel
            });
            MenuBar.addAction(panelAction, 'view');
            motionAction = new Action('roa_kettle_motion', {
                name: 'Toggle RoA Camera Motion', icon: 'motion_photos_on',
                category: 'view', condition: () => !!session,
                click() { panel.node.querySelector('[name="motion"]').click(); }
            });
            guidesAction = new Action('roa_kettle_guides', {
                name: 'Toggle RoA Frame Guides', icon: 'crop_free',
                category: 'view', condition: () => !!session,
                click() { panel.node.querySelector('[name="guides"]').click(); }
            });
            MenuBar.addAction(motionAction, 'view');
            MenuBar.addAction(guidesAction, 'view');
            settingsAction = new Action('roa_item_settings', {
                name: 'RoA First Person Settings', icon: 'tune', category: 'view',
                condition: action.condition, click: settings
            });
            MenuBar.addAction(settingsAction, 'view');
            refreshPins();
            Blockbench.on('render_frame', checkView);
            Blockbench.on('unselect_mode', restore);
            Blockbench.on('unselect_project', restore);
        },
        onunload() {
            restore();
            Blockbench.removeListener('render_frame', checkView);
            Blockbench.removeListener('unselect_mode', restore);
            Blockbench.removeListener('unselect_project', restore);
            panel.delete();
            refreshPins(true);
            action.delete();
            panelAction.delete();
            motionAction.delete();
            guidesAction.delete();
            settingsAction.delete();
        }
    });
})();
