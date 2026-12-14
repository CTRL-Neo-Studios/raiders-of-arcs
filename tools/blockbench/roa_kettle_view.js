// Load from File in Blockbench. Affects one viewport, never the model or export.
(() => {
    let action, motionAction, guidesAction, settingsAction, session;
    let motion = true, guides = true;
    const overrides = new WeakMap();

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
        const current = overrides.get(project) || {};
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
                overrides.set(project, {display, zoom, strength});
                if (session && Project === project) {
                    session.display = displayMatrix(session.view.camPers);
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

    function updateCamera({view, frame, marks}) {
        const {zoom = .8, strength = 1} = overrides.get(Project) || {};
        const name = Animation.selected?.name;
        const aim = name === 'weapon.aim' || name === 'weapon.aim_fire';
        const fov = aim ? 70 * zoom : 70;
        if (view.camPers.fov !== fov) view.setFOV(fov);

        // Read Blockbench's evaluated pose, including scrubbing, easing and blending.
        const camera = view.camPers;
        const rotation = motion && Group.all.find(group => group.name === 'roa_camera')?.mesh?.rotation;
        if (rotation) camera.rotation.set(rotation.x * strength, rotation.y * strength, rotation.z * strength, 'YXZ');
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

    function renderFirstPerson(...args) {
        const state = session;
        const {view, saved, model, display, previous} = state;
        updateCamera(state);
        // As in Display mode, apply the item transform to the model, never the
        // horizon. Limit the transform to this draw so split views stay independent.
        const auto = model.matrixAutoUpdate;
        if (auto) model.updateMatrix();
        previous.copy(model.matrix);
        try {
            model.matrixAutoUpdate = false;
            model.matrix.premultiply(display);
            model.updateMatrixWorld(true);
            if (Animation.selected?.name === 'weapon.aim') {
                const socket = Group.all.find(group => group.name === 'roa_aim')?.mesh;
                if (socket) {
                    // Translate the whole item in the camera plane, preserving
                    // the authored roll and eye distance. Never change keyframes.
                    const camera = view.camPers;
                    const delta = socket.getWorldPosition(state.socketPoint).applyMatrix4(camera.matrixWorldInverse);
                    delta.set(-delta.x, -delta.y, 0).applyQuaternion(camera.quaternion);
                    model.matrix.elements[12] += delta.x;
                    model.matrix.elements[13] += delta.y;
                    model.matrix.elements[14] += delta.z;
                    model.updateMatrixWorld(true);
                }
            }
            return saved.render.apply(view, args);
        } finally {
            model.matrix.copy(previous);
            model.matrixAutoUpdate = auto;
            model.updateMatrixWorld(true);
        }
    }

    function checkView() {
        if (session && (session.view.isOrtho || !session.view.canvas.isConnected)) restore();
    }

    function restore() {
        if (!session) return;
        const {view, saved, overlay} = session;
        session = null;
        overlay.remove();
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
            socketPoint: new THREE.Vector3(), ...framing(view)};
        view.render = renderFirstPerson;
        action.setIcon('videocam_off');
        updateCamera(session);
    }

    Plugin.register('roa_kettle_view', {
        title: 'RoA First Person View',
        author: 'Raiders of ARCs',
        icon: 'videocam',
        description: 'Preview Minecraft item transforms and camera animation in AzureLib projects.',
        version: '1.3.0',
        min_version: '5.2.0',
        variant: 'both',
        onload() {
            action = new Action('roa_kettle_view', {
                name: 'Toggle RoA First Person',
                description: 'Preview the current item or restore the previous view',
                icon: 'videocam',
                category: 'view',
                condition: () => Format?.id === 'azure_model' && Animator.open,
                click: toggle
            });
            MenuBar.addAction(action, 'view');
            motionAction = new Action('roa_kettle_motion', {
                name: 'Toggle RoA Camera Motion', icon: 'motion_photos_on',
                category: 'view', condition: () => !!session,
                click() {
                    motion = !motion;
                    motionAction.setIcon(motion ? 'motion_photos_on' : 'motion_photos_off');
                }
            });
            guidesAction = new Action('roa_kettle_guides', {
                name: 'Toggle RoA Frame Guides', icon: 'crop_free',
                category: 'view', condition: () => !!session,
                click() { guides = !guides; }
            });
            MenuBar.addAction(motionAction, 'view');
            MenuBar.addAction(guidesAction, 'view');
            settingsAction = new Action('roa_item_settings', {
                name: 'RoA First Person Settings', icon: 'tune', category: 'view',
                condition: action.condition, click: settings
            });
            MenuBar.addAction(settingsAction, 'view');
            Blockbench.on('render_frame', checkView);
            Blockbench.on('unselect_mode', restore);
            Blockbench.on('unselect_project', restore);
        },
        onunload() {
            restore();
            Blockbench.removeListener('render_frame', checkView);
            Blockbench.removeListener('unselect_mode', restore);
            Blockbench.removeListener('unselect_project', restore);
            action.delete();
            motionAction.delete();
            guidesAction.delete();
            settingsAction.delete();
        }
    });
})();
