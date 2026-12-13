// Load from File in Blockbench. Affects one viewport, never the model or export.
(() => {
    let action, motionAction, guidesAction, session;
    let motion = true, guides = true;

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
        // The mod applies an eased 0.8 multiplier to the hand projection.
        // Approximate the transition while scrubbing a standalone clip.
        const name = Animation.selected?.name;
        let aim = name === 'weapon.aim' || name === 'weapon.aim_fire' ? 1 : 0;
        if (name === 'weapon.aim.in' || name === 'weapon.aim.out') {
            const fraction = Math.min(1, Math.max(0, Timeline.time / Animation.selected.length));
            aim = name === 'weapon.aim.in' ? fraction : 1 - fraction;
        }
        const fov = 70 - 14 * aim * aim * (3 - 2 * aim);
        if (view.camPers.fov !== fov) view.setFOV(fov);

        // Read Blockbench's evaluated pose, including scrubbing, easing and blending.
        const camera = view.camPers;
        const rotation = motion && Group.all.find(group => group.name === 'roa_camera')?.mesh?.rotation;
        if (rotation) camera.rotation.set(rotation.x, rotation.y, rotation.z, 'YXZ');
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
        // Minecraft hand offset in blocks, then kettle.json in model pixels.
        const deg = Math.PI / 180;
        const offset = new THREE.Vector3(0.56, -0.52, -0.72).multiplyScalar(16)
            .add(new THREE.Vector3(-5.25, -0.25, -4)).add(camera.position);
        const display = new THREE.Matrix4()
            .makeRotationFromEuler(new THREE.Euler(3 * deg, 3 * deg, 6.75 * deg, 'XYZ'))
            .setPosition(offset)
            .multiply(new THREE.Matrix4().makeTranslation(0, -8, 0)); // AzureLib useNewOffset
        camera.near = 0.05 * 16;
        camera.zoom = 1;
        camera.updateProjectionMatrix();
        session = {view, saved, display, model: Project.model_3d, previous: new THREE.Matrix4(), ...framing(view)};
        view.render = renderFirstPerson;
        action.setIcon('videocam_off');
        updateCamera(session);
    }

    Plugin.register('roa_kettle_view', {
        title: 'RoA Kettle View',
        author: 'Raiders of ARCs',
        icon: 'videocam',
        description: 'Toggle a right-handed Minecraft first-person preview while animating the Kettle.',
        version: '1.1.0',
        min_version: '5.2.0',
        variant: 'both',
        onload() {
            action = new Action('roa_kettle_view', {
                name: 'Toggle Kettle First Person',
                description: 'Lock the current viewport to the Kettle or restore the previous view',
                icon: 'videocam',
                category: 'view',
                condition: () => Format?.id === 'azure_model' && Animator.open,
                click: toggle
            });
            MenuBar.addAction(action, 'view');
            motionAction = new Action('roa_kettle_motion', {
                name: 'Toggle Kettle Camera Motion', icon: 'motion_photos_on',
                category: 'view', condition: () => !!session,
                click() {
                    motion = !motion;
                    motionAction.setIcon(motion ? 'motion_photos_on' : 'motion_photos_off');
                }
            });
            guidesAction = new Action('roa_kettle_guides', {
                name: 'Toggle Kettle Frame Guides', icon: 'crop_free',
                category: 'view', condition: () => !!session,
                click() { guides = !guides; }
            });
            MenuBar.addAction(motionAction, 'view');
            MenuBar.addAction(guidesAction, 'view');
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
        }
    });
})();
