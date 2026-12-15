const worker = new Worker('worker.js');
let player, sound, ready = false, busy = false, pending, failed = false, selection = 0;

function report(state, id, detail = '') {
    AndroidSpeech.postMessage(JSON.stringify({state, id, detail}));
}

function stopSound() {
    if (sound) {
        sound.stop();
        sound = null;
    }
}

function startPending() {
    if (!ready || busy || !pending) return;
    busy = true;
    worker.postMessage(pending);
    pending = null;
}

function fail(message) {
    failed = true;
    pending = null;
    report('engine_error', selection, message);
}

window.stopSpeech = function () {
    selection = 0;
    pending = null;
    stopSound();
};

window.speak = function (id, request) {
    window.stopSpeech();
    selection = id;
    if (failed) {
        report('engine_error', id);
        return;
    }
    pending = {id, request};
    startPending();
};

worker.onmessage = async ({data}) => {
    if (data.ready) {
        ready = true;
        startPending();
        return;
    }
    if (data.fatal) {
        fail(data.fatal);
        return;
    }
    busy = false;
    startPending();
    if (data.id !== selection) return;
    if (data.error) {
        report('reading_error', data.id, data.error);
        return;
    }
    try {
        player ||= new AudioContext();
        await player.resume();
        const wav = data.wav.buffer.slice(data.wav.byteOffset, data.wav.byteOffset + data.wav.byteLength);
        const decoded = await player.decodeAudioData(wav);
        if (data.id !== selection) return;
        sound = player.createBufferSource();
        sound.buffer = decoded;
        sound.connect(player.destination);
        const playing = sound;
        playing.onended = () => { if (sound === playing) sound = null; };
        playing.start();
        report('playing', data.id);
    } catch (error) {
        report('reading_error', data.id, String(error));
    }
};
worker.onerror = event => fail(event.message);
worker.postMessage({init: true});
