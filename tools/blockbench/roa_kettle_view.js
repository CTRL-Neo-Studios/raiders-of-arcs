// Load from File in Blockbench. Profile exports are separate from model and animation files.
(() => {
    let action, motionAction, guidesAction, settingsAction, panelAction, session, panel;
    const overrides = new WeakMap();

    const defaults = {forward: [0, 0, -1], up: [0, 1, 0], eye_offset: [0, 0, 0]};
    function options(project) {
        if (!overrides.has(project)) {
            const binding = () => ({bone: '', ...structuredClone(defaults)});
            const location = profilePath(project);
            const o = {
                profile: defaultProfile(location), source: 'Project defaults',
                mode: 'clip', aim: 0, sprint: 0, zoom: .8, strength: 1,
                speed: 1, rpm: 400, authored: true, procedural: true,
                pitch: 2, yaw: .5, gunKick: 1, cameraKick: 1,
                gunRise: .055, gunReturn: .24, cameraRise: .055, cameraReturn: .60,
                motion: true, guides: true, gizmo: false,
                pivot: Group.all.some(group => group.name === 'roa_aim') ? 'roa_aim' : '',
                host: binding(), optic: binding(), handFit: 1, handGuides: false,
                side: 'left', left: handDefaults('left'), right: handDefaults('right')
            };
            overrides.set(project, o);
            if (location.path && typeof Filesystem !== 'undefined' && isApp) {
                Filesystem.readFile([location.path], {errorbox:false}, files => {
                    if (!files?.[0]?.content || Project !== project || overrides.get(project) !== o) return;
                    try { applyProfile(o, JSON.parse(files[0].content), location.name + '.json'); }
                    catch (error) { o.source = 'Using defaults · ' + error.message; o.profileError = true; }
                    if (session?.options === o) mountControls(session);
                });
            }
        }
        return overrides.get(project);
    }

    const sides = ['left', 'right'];
    const pointTarget = '@preview';
    function handDefaults(side) {
        const upper = side + 'UpperArm', forearm = side + 'Forearm';
        const has = name => Group.all.some(group => group.name === name);
        return {
            mode: has(upper) && has(forearm) ? 'ik' : 'rigid',
            arm: side + 'Arm', upper, forearm, strength: 1,
            target: has('roa_' + side + '_hand') ? 'roa_' + side + '_hand' : '',
            wrist: [0, 2, 0], end: [0, -6, 0], pole: [side === 'left' ? -10 : 10, -4, 4],
            point: [0, 0, 0]
        };
    }

    function profilePath(project) {
        const path = (project.save_path || '').replace(/\\/g, '/');
        const match = path.match(/^(.*\/assets\/([^/]+))\/geo\/item\/weapons\/([^/]+)\.bbmodel$/i);
        const name = match?.[3] || (project.name || 'item').toLowerCase().replace(/[^a-z0-9_.-]/g, '_');
        return {name, namespace: match?.[2] || 'roa', path: match && match[1] + '/ctrlmotion/rigs/' + name + '.json'};
    }

    function defaultProfile({name, namespace}) {
        const has = bone => Group.all.some(group => group.name === bone);
        const mask = ['trigger', 'blowback_slider'].filter(has);
        const sockets = {};
        if (has('roa_camera')) sockets.camera = 'roa_camera';
        return {
            version: 1, geometry: namespace + ':geo/item/weapons/' + name + '.geo.json',
            texture: namespace + ':textures/item/weapons/' + name + '.png',
            animations: namespace + ':animations/item/weapons/' + name + '.animation.json',
            root: 'transform', sockets,
            layers: [
                {role:'idle', clip:'weapon.idle'},
                {role:'sprint', clip:'weapon.sprinting', optional:true},
                {role:'aim', clip:'weapon.aim', optional:true},
                {role:'draw', clip:'weapon.unholster', optional:true},
                {role:'fire', clip:'weapon.fire', optional:true, mask},
                {role:'reload', clip:'weapon.reload', optional:true}
            ],
            transitions: {aim:{curve:'linear'}, sprint:{curve:'linear'}, action:{curve:'smoothstep'}}
        };
    }

    // Check against the open project. The game separately verifies the exported files in the active pack.
    function validateProfile(p) {
        const check = (ok, what) => { if (!ok) throw new Error('Check ' + what); };
        const fields = (value, names) => {
            check(value && typeof value === 'object' && !Array.isArray(value), names);
            if (names) for (const key of Object.keys(value)) check(names.includes(key), 'unknown field ' + key);
        };
        const vector = v => Array.isArray(v) && v.length === 3 && v.every(x => Number.isFinite(Math.fround(x)) && typeof x === 'number');
        const text = v => typeof v === 'string' && v.trim();
        fields(p, ['version','geometry','texture','animations','root','sockets','layers','transitions','hands','aim_socket','markers']);
        check(p.version === 1, 'profile version');
        for (const key of ['geometry','texture','animations'])
            check(text(p[key]) && /^[a-z0-9_.-]+:[a-z0-9_./-]+$/.test(p[key]), key);
        const bones = new Set(Group.all.map(g => g.name));
        check(text(p.root) && bones.has(p.root), 'root bone');
        const groups = rigGroups(p.root);
        if (p.sockets !== undefined) {
            fields(p.sockets);
            for (const [role, bone] of Object.entries(p.sockets))
                check(text(role) && (role === 'aim' ? groups : bones).has(bone), role + ' socket ' + bone);
        }
        if (p.markers !== undefined) {
            check(Array.isArray(p.markers), 'markers');
            const seen = new Set();
            for (const marker of p.markers) {
                fields(marker, ['clip','time','name','socket']);
                const {clip, time, name, socket} = marker;
                const animation = Animation.all.find(a => a.name === clip);
                check(text(name) && text(clip) && animation, 'marker name or clip ' + clip);
                check(Number.isFinite(time) && time >= 0 && time <= animation.length, 'marker time on ' + clip);
                check(socket === undefined || (text(socket) && Object.hasOwn(p.sockets || {}, socket)), 'marker socket ' + socket);
                const key = JSON.stringify([clip, time, name, socket]);
                check(!seen.has(key), 'duplicate marker ' + name);
                seen.add(key);
            }
        }
        const roles = new Set(['idle','sprint','aim','draw','fire','reload']);
        check(Array.isArray(p.layers), 'layers');
        for (const layer of p.layers) {
            fields(layer, ['role','clip','optional','mask']);
            check(roles.delete(layer.role), 'duplicate or unknown role ' + layer.role);
            check(layer.optional === undefined || typeof layer.optional === 'boolean', 'optional flag');
            check(layer.role !== 'idle' || !layer.optional, 'idle must be required');
            check(text(layer.clip) && (layer.optional || Animation.all.some(a => a.name === layer.clip)), 'clip ' + layer.clip);
            if (layer.mask !== undefined || layer.role === 'fire')
                check(Array.isArray(layer.mask) && layer.mask.length && layer.mask.every(b => bones.has(b)), layer.role + ' mask');
        }
        check(!roles.size, 'missing layers ' + [...roles].join(', '));
        if (p.transitions !== undefined) {
            fields(p.transitions, ['aim','sprint','action']);
            for (const [name, t] of Object.entries(p.transitions)) {
                const validate = (value, path, keys) => {
                    fields(value, keys);
                    check(Object.keys(value).length, path + ' transition');
                    check(value.curve === undefined || ['linear','smoothstep'].includes(value.curve), path + ' curve');
                    check(value.seconds === undefined || (Number.isFinite(value.seconds) && value.seconds >= 0 &&
                        value.seconds <= (name === 'action' ? .2 : 60)), path + ' duration');
                };
                validate(t, name, ['seconds','curve','enter','exit']);
                for (const side of ['enter','exit']) if (t[side] !== undefined)
                    validate(t[side], name + '.' + side, ['seconds','curve']);
            }
        }
        if (p.aim_socket !== undefined) {
            fields(p.aim_socket, ['bone','forward','up','eye_offset']);
            const b = {...defaults, ...p.aim_socket};
            check(groups.has(b.bone) && [b.forward,b.up,b.eye_offset].every(vector), 'aim_socket');
            const forward = new THREE.Vector3(...b.forward).normalize(), up = new THREE.Vector3(...b.up).normalize();
            check(forward.cross(up).lengthSq() > 1e-8, 'aim_socket axes');
        }
        if (p.hands !== undefined) {
            fields(p.hands, sides);
            for (const [side, h] of Object.entries(p.hands)) {
                fields(h, ['target','arm','forearm','wrist','pole','strength']);
                const arm = groups.get(h.arm), goal = groups.get(h.target);
                check(arm && goal && !under(goal, arm) && vector(h.wrist), side + ' arm, wrist and target');
                check(h.strength === undefined || (Number.isFinite(h.strength) && h.strength >= 0 && h.strength <= 1), side + ' strength');
                if (h.forearm !== undefined) check(under(groups.get(h.forearm)?.parent, arm)
                    && h.wrist.some(x => x !== 0) && vector(h.pole), side + ' forearm and pole');
            }
        }
    }

    function applyProfile(o, p, source) {
        validateProfile(p);
        o.profile = p;
        o.source = source;
        o.profileError = false;
        o.pivot = p.sockets?.aim || '';
        o.host = {bone:'', ...structuredClone(defaults), ...structuredClone(p.aim_socket)};
        for (const side of sides) {
            const hand = o[side] = handDefaults(side);
            const h = p.hands?.[side];
            hand.target = h?.target || '';
            if (!h) continue;
            hand.strength = h.strength ?? 1;
            if (h.forearm) Object.assign(hand, {mode:'ik', upper:h.arm, forearm:h.forearm, end:[...h.wrist], pole:[...h.pole]});
            else Object.assign(hand, {mode:'rigid', arm:h.arm, wrist:[...h.wrist]});
        }
    }

    function editedProfile(o) {
        const p = structuredClone(o.profile);
        p.sockets ??= {};
        if (o.pivot) p.sockets.aim = o.pivot;
        else delete p.sockets.aim;
        if (o.host.bone) p.aim_socket = structuredClone(o.host);
        else delete p.aim_socket;
        p.hands = {};
        for (const side of sides) {
            const h = o[side];
            if (!h.target || h.mode === 'off') continue;
            if (h.target === pointTarget) throw new Error('Choose a bone or disable the ' + side + ' hand before exporting a preview point.');
            const ik = h.mode === 'ik';
            const hand = p.hands[side] = {target:h.target, arm:ik ? h.upper : h.arm,
                wrist:ik ? h.end : h.wrist, strength:h.strength};
            if (ik) Object.assign(hand, {forearm:h.forearm, pole:h.pole});
        }
        return p;
    }

    function mountProfile(state, find) {
        const o = state.options, project = Project;
        const {name, path} = profilePath(project);
        const message = find('.profile-status'), editor = find('.profile-editor'), input = find('.profile-json');
        if (o.profileError) find('.profile').open = true;
        message.textContent = o.source;
        const run = fn => {
            if (session !== state || Project !== project || state.options !== o) return;
            try { fn(); } catch (error) { message.textContent = error.message; }
        };
        const load = (content, source) => run(() => {
            applyProfile(o, JSON.parse(content), source);
            mountControls(state);
            panel.node.querySelector('.profile').open = true;
            state.view.render();
        });
        find('.profile-import').onclick = () => Blockbench.import({
            type:'Rig profile', extensions:['json'], readtype:'text'
        }, files => {
            if (files?.length) load(files[0].content, files[0].name || 'Imported profile');
        });
        find('.profile-edit').onclick = () => run(() => {
            input.value = JSON.stringify(editedProfile(o), null, 2);
            editor.hidden = false;
            find('.profile-buttons').hidden = true;
        });
        find('.profile-apply').onclick = () => load(input.value, 'Edited in preview · export to save');
        find('.profile-cancel').onclick = () => {
            editor.hidden = true;
            find('.profile-buttons').hidden = false;
            message.textContent = o.source;
        };
        find('.profile-export').onclick = () => run(() => {
            const profile = editedProfile(o);
            validateProfile(profile);
            Blockbench.export({type:'Rig profile', extensions:['json'], name, startpath:path || undefined,
                content:JSON.stringify(profile, null, 2) + '\n'});
            message.textContent = o.source;
        });
    }

    function mountCues(state, find, field) {
        const o = state.options, panel = find('.cues'), status = find('.cue-status');
        const socket = field('cueSocket'), bone = field('cueBone'), alias = field('cueAlias');
        const list = field('cueList'), name = field('cueName'), clock = find('.cue-time');
        const selectedClip = () => Animation.selected?.name;
        const seconds = () => typeof Timeline === 'undefined' ? 0 : Timeline.time;
        const bindings = () => {
            const map = {...o.profile.sockets};
            if (o.pivot) map.aim = o.pivot;
            else delete map.aim;
            return map;
        };
        let previousClip, previousBones, previousPivot, markers;
        function populate(selected) {
            boneChoices(socket, Object.keys(bindings()), selected);
            socket.onchange();
        }
        socket.onchange = () => {
            alias.value = socket.value;
            bone.value = bindings()[socket.value] || '';
            status.textContent = '';
        };
        function refresh() {
            const clip = previousClip = selectedClip();
            markers = (o.profile.markers || []).filter(m => m.clip === clip).sort((a,b) => a.time - b.time);
            list.replaceChildren();
            markers.forEach((m, i) => list.add(new Option(m.time + 's · ' + m.name + (m.socket ? ' @ ' + m.socket : ''), i)));
            if (!markers.length) list.add(new Option('No markers', ''));
        }
        function edit(change) {
            try {
                if (!find('.profile-editor').hidden) throw new Error('Apply or cancel the JSON edit first.');
                const profile = structuredClone(o.profile);
                profile.sockets = bindings();
                const selected = change(profile);
                validateProfile(profile);
                o.profile = profile;
                populate(selected);
                refresh();
                o.source = status.textContent = find('.profile-status').textContent = 'Edited in preview · export to save';
            } catch (error) { status.textContent = error.message; }
        }
        find('.cue-bind').onclick = () => edit(p => {
            const role = alias.value.trim();
            if (!role || !bone.value) throw new Error('Choose a bone and enter a socket name.');
            if (role === 'aim') throw new Error('Edit the aim socket using Pivot.');
            p.sockets = {...p.sockets, [role]: bone.value};
            return role;
        });
        find('.cue-unbind').onclick = () => edit(p => {
            if (!socket.value || ['aim','camera'].includes(socket.value)) throw new Error('Choose a custom socket.');
            if (p.markers?.some(m => m.socket === socket.value)) throw new Error('Remove markers using this socket first.');
            delete p.sockets[socket.value];
            return '';
        });
        find('.cue-add').onclick = () => edit(p => {
            if (!selectedClip() || !name.value.trim()) throw new Error('Select a clip and enter a marker name.');
            const m = {clip:selectedClip(), time:seconds(), name:name.value.trim()};
            if (socket.value) m.socket = socket.value;
            (p.markers ??= []).push(m);
            return socket.value;
        });
        find('.cue-delete').onclick = () => edit(p => {
            const marker = markers[list.value];
            if (!marker) throw new Error('Select a marker.');
            p.markers.splice(o.profile.markers.indexOf(marker), 1);
            return socket.value;
        });
        find('.cue-jump').onclick = () => {
            const marker = markers[list.value];
            if (!marker) return;
            populate(marker.socket || '');
            Timeline.pause();
            Timeline.setTime(marker.time);
            Animator.preview();
        };
        state.previewCue = camera => {
            if (!panel.open) return null;
            const bones = Group.all.map(g => g.name), signature = JSON.stringify(bones);
            if (signature !== previousBones || previousPivot !== o.pivot) {
                previousBones = signature;
                previousPivot = o.pivot;
                boneChoices(bone, bones, bone.value);
                populate(socket.value);
            }
            if (!markers || previousClip !== selectedClip()) refresh();
            const t = seconds(), next = markers.find(m => m.time >= t);
            const message = (selectedClip() || 'No clip') + ' · ' + t.toFixed(3) + 's' +
                (next ? ' → ' + next.name + ' at ' + next.time + 's' : '');
            if (clock.textContent !== message) clock.textContent = message;
            if (!socket.value) return null;
            const target = bindings()[socket.value];
            const mesh = Group.all.find(g => g.name === target)?.mesh;
            if (!mesh) return null;
            const frame = new THREE.Matrix4().multiplyMatrices(camera.matrixWorldInverse, mesh.matrixWorld);
            if (!frame.determinant() || !frame.elements.every(Number.isFinite)) return null;
            const pivot = new THREE.Vector3().setFromMatrixPosition(frame);
            return {pivot, anchor:pivot, right:new THREE.Vector3(1,0,0).transformDirection(frame),
                up:new THREE.Vector3(0,1,0).transformDirection(frame), forward:new THREE.Vector3(0,0,-1).transformDirection(frame)};
        };
    }

    function boneChoices(select, names, value, allowPoint = false) {
        select.replaceChildren(new Option('None', ''));
        if (allowPoint) select.add(new Option('Preview point', pointTarget));
        for (const name of names) select.add(new Option(name, name));
        if (value && ![...select.options].some(option => option.value === value))
            select.add(new Option(value + ' (missing)', value));
        select.value = value;
    }

    function vectorField(parent, key, binding, prop, title) {
        const row = document.createElement('label');
        row.innerHTML = '<span>' + title + '</span>';
        parent.append(row);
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
        return row;
    }

    function mountHands(state, find, field) {
        const o = state.options;
        const section = find('.hands');
        const sideSelect = field('side');
        const pane = find('.hand-fields');
        const status = find('.hand-status');
        state.hands = {};
        const orbit = field('orbit');
        orbit.checked = !!state.orbit;
        if (state.orbit) section.open = true;
        orbit.onchange = () => {
            if (orbit.checked) field('handGuides').checked = o.handGuides = true;
            setOrbit(state, orbit.checked);
        };
        let names = [];
        function editSide() {
            const side = o.side;
            sideSelect.value = side;
            const hand = o[side];
            pane.replaceChildren();
            const select = (prop, label) => {
                const row = document.createElement('label');
                row.innerHTML = '<span>' + label + '</span><select name="hand_' + prop + '"></select>';
                pane.append(row);
                const input = row.lastElementChild;
                if (prop === 'mode') {
                    input.add(new Option('One piece', 'rigid'));
                    input.add(new Option('Two-bone IK', 'ik'));
                    input.add(new Option('Off', 'off'));
                    input.value = hand.mode;
                } else boneChoices(input, names, hand[prop], prop === 'target');
                input.onchange = () => {
                    hand[prop] = input.value;
                    if (prop === 'mode' || prop === 'target') editSide();
                };
            };
            select('mode', 'Solver');
            if (hand.mode === 'off') return;
            const ik = hand.mode === 'ik';
            if (ik) {
                select('upper', 'Upper');
                select('forearm', 'Forearm');
            } else select('arm', 'Arm');
            select('target', 'Target');
            pane.insertAdjacentHTML('beforeend', '<label><span>Strength</span><input name="hand_strength" type="number" min="0" max="1" step=".05"></label>');
            const strength = field('hand_strength');
            strength.value = hand.strength;
            strength.oninput = () => hand.strength = strength.valueAsNumber;
            const pin = document.createElement('button');
            pin.textContent = 'Pin current wrist';
            pin.title = 'Use the visible wrist as a temporary model-space target';
            pin.onclick = () => {
                const wrist = state.hands[side]?.wrist;
                if (!wrist) return Blockbench.showQuickMessage('Choose a valid arm first.');
                hand.point = wrist.toArray().map(value => Number(value.toFixed(5)));
                hand.target = pointTarget;
                field('handGuides').checked = o.handGuides = true;
                editSide();
            };
            pane.append(pin);
            pane.insertAdjacentHTML('beforeend', axesHeader);
            if (hand.target === pointTarget) vectorField(pane, 'hand', hand, 'point', 'Point');
            vectorField(pane, 'hand', hand, ik ? 'end' : 'wrist', 'Wrist');
            if (ik) vectorField(pane, 'hand', hand, 'pole', 'Pole');
        }
        sideSelect.onchange = () => { o.side = sideSelect.value; editSide(); };
        state.refreshHands = values => { names = values; editSide(); };
        state.reportHands = () => {
            if (!section.open) return;
            const text = state.hands[o.side]?.status || 'Disabled';
            if (status.textContent !== text) status.textContent = text;
        };
    }

    const axesHeader = '<div class="row" style="padding-left:60px;text-align:center">' +
        '<b style="flex:1;color:#ff7272">X</b><b style="flex:1;color:#80e99d">Y</b><b style="flex:1;color:#6eb4ff">Z</b></div>';

    function actionClip(o, role) {
        const name = o.profile.layers.find(layer => layer.role === role).clip;
        const selected = Animation.selected?.name;
        const useVariant = role === 'reload' && selected?.startsWith(name + '.');
        return Animation.all.find(clip => clip.name === (useVariant ? selected : name));
    }

    function mountActions(state, find, field, setMode) {
        const o = state.options;
        const auto = find('.auto-fire'), pause = find('.pause'), stop = find('.stop');
        const clock = find('.clock'), seek = field('actionTime');
        const buttons = ['fire','reload','draw'].map(role => [role, find('.' + role)]);
        for (const key of ['pitch','yaw','rpm','gunRise','gunReturn','cameraRise','cameraReturn']) {
            const input = field(key);
            input.value = o[key];
            input.oninput = () => {
                const value = input.valueAsNumber;
                if (value >= +input.min && value <= +input.max) o[key] = value;
            };
            input.onchange = () => {
                if (Number.isFinite(input.valueAsNumber))
                    o[key] = THREE.MathUtils.clamp(input.valueAsNumber, +input.min, +input.max);
                input.value = o[key];
            };
        }
        for (const key of ['authored','procedural']) {
            field(key).checked = o[key];
            field(key).onchange = () => { o[key] = field(key).checked; };
        }
        field('speed').value = String(o.speed);
        field('speed').onchange = () => {
            advanceAction(state);
            o.speed = +field('speed').value;
        };
        function start(role, automatic = false) {
            const clip = actionClip(o, role);
            if (!(clip?.length > 0) && !(role === 'fire' && o.procedural)) return;
            // Carry the selected base clip into the blend on the first trigger.
            if (o.mode === 'clip') {
                const base = o.profile.layers.find(layer => ['idle','sprint','aim'].includes(layer.role)
                    && layer.clip === Animation.selected?.name);
                if (base) for (const key of ['sprint','aim']) {
                    field(key).value = base.role === key ? 1 : 0;
                    field(key).oninput();
                }
            }
            advanceAction(state);
            const prior = state.playback;
            const shots = role === 'fire' && prior?.role === 'fire' && !prior.paused
                ? prior.shots.map(shot => ({...shot, start:shot.start - prior.time})) : [];
            if (role === 'fire') shots.push({start:0, aim:o.aim});
            o.mode = 'blend';
            setMode();
            state.playback = {role, clip, shots, time:0, last:performance.now(), automatic, paused:false};
            state.view.render();
        }
        for (const [role, button] of buttons) button.onclick = () => start(role);
        auto.onclick = () => {
            if (!state.playback?.automatic) return start('fire', true);
            advanceAction(state);
            state.playback.automatic = false;
            state.playback.paused = false;
        };
        pause.onclick = () => {
            advanceAction(state);
            if (state.playback) state.playback.paused = !state.playback.paused;
        };
        stop.onclick = () => { state.playback = null; };
        seek.oninput = () => {
            if (!state.playback || state.playback.automatic) return;
            state.playback.paused = true;
            state.playback.time = seek.valueAsNumber;
        };
        state.showPlayback = (play, duration) => {
            const running = !!play?.automatic;
            for (const [role, button] of buttons) {
                const clip = actionClip(o, role);
                const enabled = role === 'fire' ? o.procedural || (o.authored && clip?.length > 0) : clip?.length > 0;
                if (button.disabled !== !enabled) button.disabled = !enabled;
                const label = clip?.name || (enabled ? 'Procedural only' : 'No matching clip in this project');
                if (button.title !== label) button.title = label;
                if (role === 'fire' && auto.disabled !== (!enabled && !running)) auto.disabled = !enabled && !running;
            }
            if (auto.getAttribute('aria-pressed') !== String(running)) {
                auto.setAttribute('aria-pressed', String(running));
                auto.textContent = running ? 'Cease' : 'Auto';
            }
            if (pause.disabled !== !play) pause.disabled = stop.disabled = !play;
            const label = play?.paused ? 'Resume' : 'Pause';
            if (pause.textContent !== label) pause.textContent = label;
            const hidden = !play || running;
            if (seek.parentNode.hidden !== hidden) seek.parentNode.hidden = hidden;
            if (!hidden) {
                if (+seek.max !== duration) seek.max = duration;
                seek.value = play.time;
            }
            const message = play ? (play.clip?.name || 'Procedural only') + ' · ' +
                play.time.toFixed(3) + 's' + (running ? ' · ' + o.rpm + ' RPM' : '') :
                'Actions play over the blended pose.';
            if (clock.textContent !== message) clock.textContent = message;
        };
        state.showPlayback(null);
    }

    // Independent seconds since the latest trigger. Keep only kicks which could
    // still contribute at the longest supported rise + return (1.35 seconds).
    function advanceAction(state) {
        const play = state.playback, o = state.options;
        if (!play) return;
        const now = performance.now();
        if (!play.paused) play.time += (now - play.last) * o.speed / 1000;
        play.last = now;
        if (play.automatic) {
            const interval = 60 / o.rpm;
            const count = Math.floor(play.time / interval);
            if (count && !play.paused) {
                play.time -= count * interval;
                for (const shot of play.shots) shot.start -= count * interval;
                for (let i = Math.min(count - 1, Math.floor(1.35 / interval)); i >= 0; --i)
                    play.shots.push({start:-i * interval, aim:o.aim});
            }
        }
        while (play.shots.length && play.shots[0].start < -1.35) play.shots.shift();
    }

    // CtrlMotion ImpulseTrack in seconds. Each shot captures its ADS reduction.
    function recoilCurve(age, rise, recovery, gun) {
        if (age <= 0 || age >= rise + recovery) return 0;
        if (age < rise) return THREE.MathUtils.smoothstep(age, 0, rise);
        const t = (age - rise) / recovery;
        if (!gun) return 1 - THREE.MathUtils.smootherstep(t, 0, 1);
        return t < .62 ? 1 - 1.09 * THREE.MathUtils.smoothstep(t, 0, .62)
            : -.09 * (1 - THREE.MathUtils.smoothstep(t, .62, 1));
    }

    function actionFade(profile, side) {
        const role = profile.transitions?.action;
        return {seconds:role?.[side]?.seconds ?? role?.seconds ?? .1,
            curve:role?.[side]?.curve ?? role?.curve ?? 'smoothstep'};
    }

    function sampleAction(state, notes) {
        advanceAction(state);
        const play = state.playback, o = state.options;
        if (!play) {
            state.showPlayback(null);
            return;
        }
        const {role, clip, time} = play;
        const fire = role === 'fire';
        const length = clip?.length || 0;
        const entry = actionFade(o.profile, 'enter'), exit = actionFade(o.profile, 'exit');
        const lead = role === 'reload' ? entry.seconds : 0;
        const duration = fire ? Math.max(length, o.gunRise + o.gunReturn, o.cameraRise + o.cameraReturn)
            : role === 'reload' ? lead + length + exit.seconds : length;
        if ((!play.automatic && !play.paused && time >= duration) || (clip && !Animation.all.includes(clip))) {
            state.playback = null;
            state.showPlayback(null);
            return;
        }
        state.showPlayback(play, duration);
        let weight = 1, gun = 0, camera = 0;
        if (fire) {
            weight = o.authored && time < length ? 1 : 0;
            if (o.authored && !length) notes.push('Missing fire clip');
            if (!o.authored && !o.procedural) notes.push('Both fire previews off');
            if (o.procedural) for (const shot of play.shots) {
                const age = time - shot.start, scale = 1 - .5 * shot.aim;
                gun += recoilCurve(age, o.gunRise, o.gunReturn, true) * scale * o.gunKick;
                camera += recoilCurve(age, o.cameraRise, o.cameraReturn, false) * scale * o.cameraKick;
            }
        } else {
            const entering = time < lead;
            const fade = entering ? entry : exit;
            const remaining = entering ? time : duration - time;
            const t = fade.seconds ? THREE.MathUtils.clamp(remaining / fade.seconds, 0, 1)
                : Number(time < duration);
            weight = fade.curve === 'linear' ? t : THREE.MathUtils.smoothstep(t, 0, 1);
        }
        return {role, clip, time:THREE.MathUtils.clamp(time - lead, 0, length), weight, gun, camera, fit:fire ? 1 : 1 - weight};
    }

    // A native dockable panel. Keep controls out of the viewport and the project file.
    function mountControls(state) {
        state.playback = null;
        const o = state.options;
        const form = document.createElement('div');
        form.className = 'roa_preview';
        form.innerHTML = `
            <style>
                .roa_preview {padding: 6px 10px 12px; overflow: auto; min-height:0; width:100%}
                .roa_preview label {display:flex; align-items:center; gap:6px; min-height:26px; margin:2px 0}
                .roa_preview select, .roa_preview input[type=range], .roa_preview input[type=text] {min-width:0; flex:1; width:100%}
                .roa_preview select {appearance:auto; cursor:pointer}
                .roa_preview input[type=checkbox] {appearance:auto; min-width:16px; height:16px; accent-color:var(--color-accent)}
                .roa_preview input[type=checkbox]::before {content:none}
                .roa_preview select, .roa_preview input[type=number], .roa_preview input[type=text] {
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
                .roa_preview .hands summary {color:var(--color-accent)}
                .roa_preview .actions button {min-width:54px}
                .roa_preview .actions button[aria-pressed=true], .roa_preview .fire {
                    background:var(--color-accent); color:var(--color-accent_text)}
                .roa_preview .actions button:disabled {opacity:.5}
                .roa_preview .actions .row label {flex:1; margin:0; white-space:nowrap}
                .roa_preview .actions .clock {font-variant-numeric:tabular-nums}
                .roa_preview .hand-fields button {width:100%; margin-top:3px}
                .roa_preview .hand-status, .roa_preview .legend {font-size:12px; line-height:1.45; overflow-wrap:anywhere}
                .roa_preview .hand-status {margin:4px 0; padding:4px 6px; background:var(--color-back)}
                .roa_preview [hidden] {display:none}
            </style>
            <label><span>Pose</span><select name="mode">
                <option value="clip">Selected clip</option><option value="blend">Blend layers</option>
            </select></label>
            <div class="weights"></div>
            <div class="row presets"><button>Idle</button><button>Sprint</button><button>Aim</button></div>
            <div class="status" role="status"></div>
            <details class="actions" open><summary>Actions</summary>
                <div class="row"><button class="fire">Fire</button>
                    <button class="auto-fire" aria-pressed="false" title="Toggle automatic fire">Auto</button>
                    <label>RPM<input name="rpm" type="number" min="30" max="1800" step="10"></label></div>
                <div class="row"><button class="reload">Reload</button><button class="draw">Unholster</button></div>
                <div class="row"><button class="pause">Pause</button><button class="stop">Stop</button>
                    <label>Speed<select name="speed"><option value="0.1">0.1×</option><option value="0.25">0.25×</option>
                        <option value="0.5">0.5×</option><option value="1">1×</option>
                        <option value="1.5">1.5×</option><option value="2">2×</option></select></label></div>
                <label class="seek" hidden><input type="range" name="actionTime" aria-label="Action time in seconds" min="0" step=".001"></label>
                <div class="clock legend"></div>
                <div class="row"><label><input type="checkbox" name="authored"> Authored fire</label>
                    <label><input type="checkbox" name="procedural"> Procedural</label></div>
                <details class="recoil"><summary>Procedural recoil</summary>
                    <div class="legend">Preview only · degrees per shot before ADS reduction</div>
                    <div class="row"><label>Pitch<input name="pitch" type="number" min="0" max="30" step=".1"></label>
                        <label>Yaw<input name="yaw" type="number" min="-15" max="15" step=".1"></label></div>
                    <div class="kick-weights"></div>
                    <div class="legend">Rise and return in seconds</div>
                    <label><span>Gun</span><input name="gunRise" aria-label="Gun rise" type="number" min=".015" max=".15" step=".005">
                        <input name="gunReturn" aria-label="Gun return" type="number" min=".08" max=".6" step=".005"></label>
                    <label><span>Camera</span><input name="cameraRise" aria-label="Camera rise" type="number" min=".015" max=".15" step=".005">
                        <input name="cameraReturn" aria-label="Camera return" type="number" min=".1" max="1.2" step=".005"></label>
                </details>
            </details>
            <details class="profile"><summary>Rig profile</summary>
                <div class="legend profile-status" role="status"></div>
                <div class="row profile-buttons"><button class="profile-import">Import</button>
                    <button class="profile-edit">Edit JSON</button><button class="profile-export">Export</button></div>
                <div class="profile-editor" hidden>
                    <textarea class="profile-json" aria-label="Rig profile JSON" spellcheck="false"
                        style="width:100%;height:260px;white-space:pre;font-family:monospace;font-size:12px"></textarea>
                    <div class="row"><button class="profile-apply">Apply</button><button class="profile-cancel">Cancel</button></div>
                </div>
            </details>
            <details class="cues"><summary>Sockets &amp; markers</summary>
                <label><span>Socket</span><select name="cueSocket"></select></label>
                <label><span>Name</span><input type="text" name="cueAlias" placeholder="New socket"></label>
                <label><span>Bone</span><select name="cueBone"></select></label>
                <div class="row"><button class="cue-bind">Bind socket</button><button class="cue-unbind">Remove socket</button></div>
                <div class="legend cue-time"></div>
                <label><span>Marker</span><input type="text" name="cueName" placeholder="Marker name"></label>
                <div class="legend">Markers use the selected socket. Choose None for an unbound marker.</div>
                <div class="row"><button class="cue-add">Add at playhead</button></div>
                <label><span>On clip</span><select name="cueList"></select></label>
                <div class="row"><button class="cue-jump">Jump to</button><button class="cue-delete">Remove marker</button></div>
                <div class="legend cue-status" role="status"></div>
            </details>
            <details class="hands"><summary>Hands &amp; IK</summary>
                <div class="row"><label><input type="checkbox" name="handGuides"> Show hand guides</label>
                <label title="Orbit the model with hand fitting active and first-person framing off"><input type="checkbox" name="orbit"> Orbit rig</label></div>
                <div class="legend"><span style="color:#68e2ed">○ Wrist</span> · <span style="color:#ffce72">◇ Target</span> · <span style="color:#d7a5ff">+ Pole</span></div>
                <div class="hand-weight"></div>
                <label><span>Hand</span><select name="side"><option value="left">Left</option><option value="right">Right</option></select></label>
                <div class="hand-status"></div>
                <div class="hand-fields"></div>
            </details>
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
        field('mode').onchange = event => {
            if (event.target.value === 'clip') {
                state.playback = null;
                state.showPlayback(null);
            }
            o.mode = event.target.value;
            setMode();
        };
        setMode();
        function range(parent, key, label, min = 0, max = 1) {
            const row = document.createElement('label');
            row.innerHTML = '<span>' + label + '</span><input name="' + key +
                '" type="range" min="' + min + '" max="' + max + '" step="0.01"><output></output>';
            find(parent).append(row);
            const input = field(key);
            input.oninput = () => {
                o[key] = input.valueAsNumber;
                row.lastElementChild.textContent = Math.round(o[key] * 100) + '%';
            };
            input.value = o[key];
            input.oninput();
        }
        range('.hand-weight', 'handFit', 'Fit');
        mountProfile(state, find);
        mountCues(state, find, field);
        mountHands(state, find, field);
        range('.weights', 'aim', 'ADS');
        range('.weights', 'sprint', 'Sprint');
        range('.kick-weights', 'gunKick', 'Gun', 0, 2);
        range('.kick-weights', 'cameraKick', 'Camera', 0, 2);
        mountActions(state, find, field, setMode);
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
        for (const key of ['motion', 'guides', 'gizmo', 'handGuides']) {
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
                '"></select></label>' + axesHeader);
            field(key).onchange = () => binding.bone = field(key).value;
            for (const [prop, title] of [['eye_offset','Eye (px)'], ['forward','Forward'], ['up','Up']]) {
                vectorField(section, key, binding, prop, title);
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
                boneChoices(field(key), names, selected);
            }
            state.refreshHands(names);
        };
        find('.settings').onclick = settings;
        find('.reset').onclick = () => {
            if (state.orbit) setOrbit(state, false);
            const display = o.display;
            overrides.delete(Project);
            state.options = options(Project);
            state.options.display = display;
            mountControls(state);
        };
    }

    function itemDisplay() {
        // Use the live Display slot. The sibling JSON still has the exporter's
        // Y adjustment until Gradle processes it and can lag unsaved edits.
        return overrides.get(Project)?.display ?? Project.display_settings?.firstperson_righthand ?? {};
    }

    function settings() {
        const project = Project;
        const current = options(project);
        new Dialog({
            id: 'roa_item_preview',
            title: 'RoA First Person Settings',
            form: {
                item: {label: 'Item model override', type: 'file', extensions: ['json'], readtype: 'text', return_as: 'file'},
                raw: {label: 'Override is a raw AzureLib export', type: 'checkbox', value: true},
                automatic: {label: 'Clear previous override', type: 'checkbox', value: false},
                zoom: {label: 'Aim FOV multiplier', type: 'number', min: .1, max: 1, step: .01, value: current.zoom ?? .8},
                strength: {label: 'Camera motion', type: 'range', min: 0, max: 1, step: .01, value: current.strength ?? 1}
            },
            onConfirm({item, raw, automatic, zoom, strength}) {
                let display = automatic ? undefined : current.display;
                if (item) {
                    try {
                        const model = JSON.parse(item.content);
                        if (!model.display && model.parent !== 'builtin/entity') throw Error();
                        display = model.display?.firstperson_righthand ?? {};
                        if (raw && display.translation) display.translation[1] += 8;
                    } catch {
                        Blockbench.showQuickMessage('Choose a Minecraft item display JSON.');
                        return false;
                    }
                }
                Object.assign(current, {display, zoom, strength});
                if (session && Project === project) {
                    session.display = displayMatrix();
                    mountControls(session);
                }
            }
        }).show();
    }

    const displayEye = new THREE.Vector3(0, 24, 32.4);
    function displayMatrix() {
        const {rotation = [0, 0, 0], translation = [0, 0, 0], scale = [1, 1, 1]} = itemDisplay();
        const offset = new THREE.Vector3(.56, -.52, -.72).multiplyScalar(16)
            .add(new THREE.Vector3(...translation)).add(displayEye);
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
        const center = element(overlay, 'left:50%;top:50%;transform:translate(-50%,-50%);' +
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
        return {overlay, frame, marks, center};
    }

    function setOrbit(state, enabled) {
        const {view, saved, center, frame} = state;
        const camera = view.camPers;
        state.orbit = enabled;
        view.controls.enabled = enabled;
        view.controls.unlinked = !enabled;
        center.style.display = enabled ? 'none' : '';
        if (enabled) {
            frame.style.display = 'none';
            camera.copy(state.orbitCamera || saved.camera);
            view.controls.target.copy(state.orbitTarget || saved.target);
            if (!state.orbitCamera && (saved.ortho || camera.position.distanceTo(saved.target) < 1))
                camera.position.set(-28, 16, 28).add(saved.target);
            view.controls.update();
        } else {
            state.orbitCamera = camera.clone();
            state.orbitTarget = view.controls.target.clone();
            camera.position.copy(displayEye);
            camera.near = .8;
            camera.zoom = 1;
        }
        view.resize();
        camera.updateProjectionMatrix();
    }

    function updateCamera({view, overlay, frame, marks, options, orbit}, rotation, aim, kick) {
        const {zoom, strength, motion, guides} = options;
        // Fixed-ratio previews can be letterboxed inside the viewport node.
        if (view.width && view.height) {
            overlay.style.width = view.width + 'px';
            overlay.style.height = view.height + 'px';
            overlay.style.margin = 'auto';
        }
        if (orbit) {
            view.camPers.updateMatrixWorld();
            return;
        }
        const fov = 70 * (1 + aim * (zoom - 1));
        if (view.camPers.fov !== fov) view.setFOV(fov);

        // Read Blockbench's evaluated pose, including scrubbing, easing and blending.
        const camera = view.camPers;
        if (motion && rotation) camera.rotation.set(rotation.x * strength, rotation.y * strength, rotation.z * strength, 'YXZ');
        else camera.rotation.set(0, 0, 0, 'YXZ');
        // Player recoil turns the world view, while only authored camera motion
        // moves the hand relative to the eye. Carry the model with the player.
        let carry;
        if (motion && kick) {
            const inverse = camera.quaternion.clone().invert();
            camera.rotation.x += THREE.MathUtils.degToRad(options.pitch * kick);
            camera.rotation.y -= THREE.MathUtils.degToRad(options.yaw * kick);
            const delta = camera.quaternion.clone().multiply(inverse);
            const offset = camera.position.clone().sub(camera.position.clone().applyQuaternion(delta));
            carry = new THREE.Matrix4().makeRotationFromQuaternion(delta).setPosition(offset);
        }
        camera.updateMatrixWorld();
        view.controls.target.set(0, 0, -16).applyQuaternion(camera.quaternion).add(camera.position);

        frame.style.display = guides ? 'block' : 'none';
        if (!guides) return carry;
        // White corners stay screen-fixed. Project the amber registration marks
        // through the camera so its motion is visible even on a blank background.
        const halfHeight = Math.tan(fov * Math.PI / 360);
        for (const {x, y, plus, point} of marks) {
            point.set(x * .80 * halfHeight * camera.aspect, y * .73 * halfHeight, -1)
                .add(camera.position).project(camera);
            plus.style.left = (50 + 50 * point.x) + '%';
            plus.style.top = (50 - 50 * point.y) + '%';
        }
        return carry;
    }

    // GunModelRenderer applies local translation in blocks and X/Y/Z rotations
    // after the aim solve. Applying this before fitting would erase the kick.
    function kickItem(model, o, strength) {
        const pitch = o.pitch * strength, yaw = o.yaw * strength;
        const rotation = new THREE.Euler(...[pitch * 1.6, -yaw, yaw * .85].map(THREE.MathUtils.degToRad), 'XYZ');
        model.matrix.multiply(new THREE.Matrix4().makeRotationFromEuler(rotation)
            .setPosition(0, pitch * .004 * 16, pitch * .046 * 16));
        model.updateMatrixWorld(true);
    }

    // AzureLib's inclusive mask covers each named bone and its descendants.
    function inMask(group, mask) {
        for (let node = group; node && node !== 'root'; node = node.parent)
            if (mask.includes(node.name)) return true;
        return false;
    }

    // Use existing animators only. getBoneAnimator() would create tracks in the project.
    // Blockbench's interpolate() reads animation.time, including per-clip loop wrapping.
    function blendLayers(state, changed, notes, action) {
        const o = state.options;
        const layers = [];
        for (const {role, clip:name, mask} of o.profile.layers) {
            const active = action?.role === role;
            const weight = active ? action.weight : role === 'idle' ? 1 : role === 'sprint' ? o.sprint : role === 'aim' ? o.aim : 0;
            if (!weight) continue;
            if (active && mask?.length === 0) notes.push('Empty ' + role + ' mask · choose bones in Rig profile');
            const clip = active ? action.clip : Animation.all.find(a => a.name === name);
            if (clip) layers.push({clip, weight, mask, active});
            else notes.push('Missing ' + name);
        }
        const last = Animator._last_values;
        const clock = action && typeof Timeline !== 'undefined' ? Timeline : null;
        const playhead = clock?.time;
        let cameraRotation;
        try {
            for (const group of Group.all) {
                const mesh = group.mesh;
                if (!mesh?.fix_position || !mesh.fix_rotation) continue;
                const position = new THREE.Vector3(), angles = new THREE.Vector3(), scale = new THREE.Vector3(1, 1, 1);
                for (const {clip, weight, mask, active} of layers) {
                    if (mask && !inMask(group, mask)) continue;
                    const track = clip.animators[group.uuid];
                    if (!track?.interpolate) continue;
                    // Blockbench 5 reads Timeline.time through Animation.time.
                    // Do not call setTime(), which seeks the editor and updates its UI.
                    if (clock) clock.time = active ? action.time : playhead;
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
                if (group.name === o.profile.sockets?.camera) cameraRotation = rotation;
                Object.assign(saveMesh(changed, mesh), {rotation, scale});
                mesh.matrix.compose(position.add(mesh.fix_position), new THREE.Quaternion().setFromEuler(rotation), scale);
            }
        } finally {
            if (clock) clock.time = playhead;
            Animator._last_values = last;
        }
        return cameraRotation;
    }

    function rigGroups(root = 'transform') {
        const groups = new Map();
        for (const group of Group.all) {
            for (let parent = group; parent && parent !== 'root'; parent = parent.parent) {
                if (parent.name === root) {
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
        const right = socket.right || new THREE.Vector3().crossVectors(forward, up).normalize();
        line(x, anchor.clone().addScaledVector(right, length));
        line(y, anchor.clone().addScaledVector(up, length));
        line(z, anchor.clone().addScaledVector(forward, length));
        node.style.display = 'block';
    }

    // Work in model pixels, before the first-person display and socket transforms.
    function localFrame(mesh, model) {
        const frame = new THREE.Matrix4();
        for (let node = mesh; node && node !== model; node = node.parent) frame.premultiply(node.matrix);
        return frame;
    }

    function under(mesh, ancestor) {
        for (let node = mesh; node; node = node.parent) if (node === ancestor) return true;
        return false;
    }

    function saveMesh(changed, mesh) {
        if (!changed.has(mesh)) {
            changed.set(mesh, {matrix: mesh.matrix.clone(), auto: mesh.matrixAutoUpdate,
                rotation: mesh.rotation, scale: mesh.scale});
            mesh.matrixAutoUpdate = false;
        }
        return changed.get(mesh);
    }

    // AzureLib blends the nearest local ZYX Euler representation of each solved
    // joint. Equivalent rotations can otherwise take opposite paths at half fit.
    function blendRotation(original, solved, weight) {
        const e = new THREE.Euler().setFromQuaternion(solved, 'ZYX');
        const delta = (angle, from) => Math.atan2(Math.sin(angle - from), Math.cos(angle - from));
        const distance = (x, y, z) => new THREE.Vector3(
            delta(x, original.x), delta(y, original.y), delta(z, original.z));
        const a = distance(e.x, e.y, e.z);
        const b = distance(e.x + Math.PI, Math.PI - e.y, e.z + Math.PI);
        const d = a.lengthSq() <= b.lengthSq() ? a : b;
        return new THREE.Euler(original.x + d.x * weight, original.y + d.y * weight,
            original.z + d.z * weight, 'ZYX');
    }

    function solveElbow(model, changed, upper, forearm, result, weight) {
        const {shoulder, elbow, wrist, target, pole} = result;
        const a = shoulder.clone().sub(elbow), b = wrist.clone().sub(elbow);
        const reach = target.clone().sub(shoulder);
        const l1 = a.length(), l2 = b.length(), distance = reach.length();
        if (Math.min(l1, l2, distance) < .0002) return 'Degenerate arm or target';
        const low = Math.abs(l1 - l2), high = l1 + l2;
        const d = THREE.MathUtils.clamp(distance, low + .0016, high - .0016);
        const axis = a.clone().cross(b);
        if (axis.lengthSq() < 1e-12)
            axis.set(-1, 0, 0).transformDirection(localFrame(upper, model));
        const bend = Math.acos(THREE.MathUtils.clamp((l1*l1 + l2*l2 - d*d) / (2*l1*l2), -1, 1));
        const hinge = new THREE.Quaternion().setFromAxisAngle(axis.normalize(), bend - a.angleTo(b));
        const bent = b.applyQuaternion(hinge).sub(a);
        const direction = reach.normalize();
        const swing = new THREE.Quaternion().setFromUnitVectors(bent.normalize(), direction);
        const from = a.negate().applyQuaternion(swing).projectOnPlane(direction);
        const to = pole.clone().sub(shoulder).projectOnPlane(direction);
        if (from.lengthSq() > 1e-10 && to.lengthSq() > 1e-10) {
            const twist = Math.atan2(direction.dot(from.clone().cross(to)), from.dot(to));
            swing.premultiply(new THREE.Quaternion().setFromAxisAngle(direction, twist));
        }
        // Both corrections are relative to the original pose. Rotate the child first.
        function rotate(mesh, turn) {
            const saved = saveMesh(changed, mesh);
            const parent = new THREE.Quaternion();
            for (let node = mesh.parent; node && node !== model; node = node.parent) {
                const rotation = changed.get(node)?.rotation || node.rotation;
                parent.premultiply(new THREE.Quaternion().setFromEuler(rotation));
            }
            const original = new THREE.Quaternion().setFromEuler(saved.rotation);
            const solved = parent.clone().invert().multiply(turn).multiply(parent).multiply(original);
            const euler = saved.rotation.order === 'ZYX' ? saved.rotation :
                new THREE.Euler().setFromQuaternion(original, 'ZYX');
            const blended = blendRotation(euler, solved, weight);
            mesh.matrix.compose(new THREE.Vector3().setFromMatrixPosition(mesh.matrix),
                new THREE.Quaternion().setFromEuler(blended), saved.scale);
        }
        if (weight > 0) {
            rotate(forearm, hinge);
            rotate(upper, swing);
        }
        return distance > high || distance < low ? 'Out of reach' : '';
    }

    function fitHand(model, groups, changed, hand, weight) {
        if (hand.mode === 'off') return;
        if (!(hand.strength >= 0 && hand.strength <= 1)) return {status:'Check strength (0–1)'};
        weight *= hand.strength;
        const ik = hand.mode === 'ik';
        const arm = groups.get(ik ? hand.forearm : hand.arm);
        const upper = ik && groups.get(hand.upper);
        if (!arm || (ik && !upper)) return {status: 'Choose ' + (ik ? 'both arm segments' : 'an arm')};
        if (ik && (arm === upper || !under(arm.parent, upper)))
            return {status: 'Forearm must descend from upper arm'};
        const offset = ik ? hand.end : hand.wrist;
        if (!offset.every(Number.isFinite) || (ik && !hand.pole.every(Number.isFinite)))
            return {status: 'Check wrist and pole values'};
        const origin = node => new THREE.Vector3().setFromMatrixPosition(localFrame(node, model));
        const wrist = () => new THREE.Vector3(...offset).applyMatrix4(localFrame(arm, model));
        const result = {start: wrist(), wrist: wrist(), base: origin(arm)};
        if (ik) Object.assign(result, {shoulder: origin(upper), elbow: result.base, pole: new THREE.Vector3(...hand.pole)});
        const goal = groups.get(hand.target);
        if (hand.target === pointTarget && hand.point.every(Number.isFinite)) {
            result.target = new THREE.Vector3(...hand.point);
        } else if (!goal) {
            result.status = hand.target === pointTarget ? 'Check point values' : 'No target · showing authored wrist';
            return result;
        } else if (under(goal, upper || arm)) {
            result.status = 'Choose a target outside the arm';
            return result;
        } else result.target = origin(goal);
        let warning = '';
        if (ik) {
            warning = solveElbow(model, changed, upper, arm, result, weight);
            result.elbow = origin(arm);
        } else if (weight > 0) {
            const parent = localFrame(arm.parent, model);
            if (Math.abs(parent.determinant()) < 1e-9) warning = 'Collapsed parent';
            else {
                const inverse = parent.invert();
                const shift = result.target.clone().applyMatrix4(inverse)
                    .sub(result.wrist.clone().applyMatrix4(inverse)).multiplyScalar(weight);
                saveMesh(changed, arm);
                arm.matrix.setPosition(new THREE.Vector3().setFromMatrixPosition(arm.matrix).add(shift));
            }
        }
        result.wrist = wrist();
        const error = result.wrist.distanceTo(result.target);
        result.status = [warning, Math.round(weight * 100) + '% fit', error.toFixed(2) + ' px gap']
            .filter(Boolean).join(' · ');
        return result;
    }

    function handWeight(o) {
        if (o.mode === 'blend') return o.handFit;
        const clip = Animation.selected;
        const reload = o.profile.layers.find(l => l.role === 'reload').clip;
        if (clip?.name === reload || clip?.name?.startsWith(reload + '.')) return 0;
        if (clip?.name === o.profile.layers.find(l => l.role === 'draw').clip) {
            const fade = actionFade(o.profile, 'exit');
            const duration = fade.seconds;
            const t = duration ? THREE.MathUtils.clamp(1 - (clip.length - Timeline.time) / duration, 0, 1)
                : Number(Timeline.time >= clip.length);
            return o.handFit * (fade?.curve === 'linear' ? t : THREE.MathUtils.smoothstep(t, 0, 1));
        }
        return o.handFit;
    }

    function handOverlay(overlay, side) {
        const node = element(overlay, 'inset:0;filter:drop-shadow(0 1px 2px #000);display:none;');
        node.className = 'roa-hand-' + side;
        node.innerHTML = `<svg width="100%" height="100%" fill="none" stroke-width="2">
            <path stroke="#e2e7f4" stroke-width="1" stroke-dasharray="3 4"/>
            <path stroke="#68e2ed"/>
            <path stroke="#d7a5ff" stroke-dasharray="4 3" stroke-width="1.5"/>
            <path stroke="#ffce72"/>
            <circle r="5" stroke="#68e2ed" fill="#11162088"/>
            <text fill="white" font-size="12" font-weight="bold">${side === 'left' ? 'L' : 'R'}</text>
        </svg>`;
        return node;
    }

    function drawHand(node, view, model, pose) {
        if (!pose?.wrist) {
            node.style.display = 'none';
            return;
        }
        const camera = view.camPers;
        const width = view.width || view.canvas.clientWidth, height = view.height || view.canvas.clientHeight;
        const mv = new THREE.Matrix4().multiplyMatrices(camera.matrixWorldInverse, model.matrixWorld);
        const project = point => {
            if (!point) return;
            const p = point.clone().applyMatrix4(mv);
            if (p.z >= -camera.near) return;
            p.applyMatrix4(camera.projectionMatrix);
            if (Number.isFinite(p.x + p.y)) return [(1 + p.x) * width / 2, (1 - p.y) * height / 2];
        };
        const [ghost, chain, poleLine, diamond, wrist, label] = node.firstChild.children;
        const start = project(pose.start), end = project(pose.wrist), target = project(pose.target);
        const joint = project(pose.elbow || pose.base), shoulder = project(pose.shoulder), pole = project(pose.pole);
        const segment = (a, b) => a && b ? 'M' + a + 'L' + b : '';
        ghost.setAttribute('d', segment(start, end) + segment(end, target));
        chain.setAttribute('d', segment(shoulder, joint) + segment(joint, end));
        poleLine.setAttribute('d', pole ? segment(joint, pole) + 'M' + pole + 'm-6,0h12m-6,-6v12' : '');
        diamond.setAttribute('d', target ? 'M' + target + 'm0,-10l10,10l-10,10l-10,-10Z' : '');
        if (end) {
            wrist.setAttribute('cx', end[0]);
            wrist.setAttribute('cy', end[1]);
            label.setAttribute('x', end[0] + 12);
            label.setAttribute('y', end[1] - 7);
        }
        wrist.style.display = label.style.display = end ? '' : 'none';
        node.style.display = 'block';
    }

    function renderFirstPerson(...args) {
        const state = session;
        const {view, saved, model, display, previous, options: o} = state;
        const auto = model.matrixAutoUpdate;
        if (auto) model.updateMatrix();
        previous.copy(model.matrix);
        const changed = new Map(), notes = [];
        try {
            const blend = o.mode === 'blend';
            if (!blend) state.showPlayback(null);
            const active = blend ? sampleAction(state, notes) : null;
            const rotation = blend ? blendLayers(state, changed, notes, active)
                : Group.all.find(group => group.name === o.profile.sockets?.camera)?.mesh?.rotation;
            const aimClip = o.profile.layers.find(l => l.role === 'aim').clip;
            const fit = active?.fit ?? 1;
            const aim = blend ? o.aim * fit : Number([aimClip, 'weapon.aim_fire'].includes(Animation.selected?.name));
            const carry = updateCamera(state, rotation, aim, active?.camera);
            model.matrixAutoUpdate = false;
            const groups = rigGroups(o.profile.root);
            state.refreshBones(groups);
            model.updateMatrixWorld(true);
            const weight = handWeight(o) * fit;
            for (const side of sides)
                state.hands[side] = fitHand(model, groups, changed, o[side], weight);
            state.reportHands();
            if (!state.orbit) model.matrix.premultiply(display);
            if (carry) model.matrix.premultiply(carry);
            model.updateMatrixWorld(true);
            const socket = resolveSocket(groups, view.camPers, o, notes);
            const align = !state.orbit && aim && socket;
            if (align) fitSocket(state, socket, aim);
            const gun = !state.orbit && active?.gun;
            if (gun) kickItem(model, o, gun);
            const label = socket ? socket.source + ' · ' + socket.name : 'authored pose';
            const info = state.orbit ? 'Orbit rig · first-person alignment paused' :
                'Fit ' + (socket ? Math.round(aim * 100) : 0) + '% · ' + label;
            const status = [info, ...notes].join(' — ');
            if (state.status.textContent !== status) state.status.textContent = status;
            drawSocket(state.cueAxes, view.camPers, state.previewCue(view.camPers));
            drawSocket(state.axes, view.camPers, o.gizmo && socket &&
                (align || gun ? resolveSocket(groups, view.camPers, o, []) : socket));
            for (const side of sides)
                drawHand(state.guides[side], view, model, o.handGuides && state.hands[side]);
            return saved.render.apply(view, args);
        } finally {
            for (const [mesh, {matrix, auto}] of changed) {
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
        camera.position.copy(displayEye);
        const display = displayMatrix();
        camera.near = 0.05 * 16;
        camera.zoom = 1;
        camera.updateProjectionMatrix();
        session = {view, saved, display, model: Project.model_3d, previous: new THREE.Matrix4(),
            options: options(Project), ...framing(view)};
        session.axes = socketOverlay(session.overlay);
        session.cueAxes = socketOverlay(session.overlay);
        session.cueAxes.className = 'roa-cue-axes';
        session.guides = Object.fromEntries(sides.map(side => [side, handOverlay(session.overlay, side)]));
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
        description: 'Preview first-person actions, recoil, hand targets, two-bone IK, socket alignment and camera animation in AzureLib projects.',
        version: '1.10.0',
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
