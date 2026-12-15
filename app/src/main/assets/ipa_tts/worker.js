/* Run the upstream dictionary adapter against the locally packaged models. */
const base = new URL('engine/', self.location.href).href;
const sessions = {};
let py;

self.infer = async function (name, feeds) {
    const session = sessions[name], inputs = {};
    for (const key of session.inputNames) {
        const array = feeds.get(key), buffer = array.getBuffer('f32');
        try {
            inputs[key] = new ort.Tensor('float32', buffer.data.slice(), Array.from(buffer.shape));
        } finally {
            buffer.release();
            array.destroy();
        }
    }
    const result = (await session.run(inputs))[session.outputNames[0]];
    return {data: result.data, dims: Array.from(result.dims)};
};

async function openEngine() {
    const fetchAsset = self.fetch.bind(self);
    const libraryUrl = base + 'python_stdlib.zip';
    const response = await fetchAsset(libraryUrl);
    if (!response.ok) throw Error('Missing Python standard library');
    const library = await response.arrayBuffer();
    if (new Uint8Array(library)[0] !== 0x50) throw Error('Invalid Python standard library');
    self.fetch = (request, options) => {
        const url = typeof request === 'string' ? request : request.url || request.href;
        if (url === libraryUrl) return Promise.resolve(new Response(library.slice(0)));
        return fetchAsset(request, options);
    };
    importScripts(base + 'pyodide.js', base + 'pyodide.asm.js', base + 'ort.wasm.min.js');
    ort.env.wasm.numThreads = 1;
    ort.env.wasm.proxy = false;
    ort.env.wasm.wasmPaths = base;
    await Promise.all([
        (async () => {
            for (const name of ['ipa2tract_lite.onnx', 'tract2vox_lite.onnx']) {
                sessions[name] = await ort.InferenceSession.create(base + name, {executionProviders: ['wasm']});
            }
        })(),
        (async () => {
            py = await loadPyodide({indexURL: base, packages: ['numpy']});
            const response = await fetch(base + 'source.zip');
            if (!response.ok) throw Error('Missing synthesis sources');
            py.unpackArchive(await response.arrayBuffer(), 'zip', {extractDir: '/engine'});
            py.runPython("import sys\nsys.path.insert(0, '/engine')\nfrom render import Reader\nfrom dictionary_voice import synthesize\nreader = Reader()");
        })()
    ]);
}

self.onmessage = async ({data}) => {
    if (data.init) {
        try {
            await openEngine();
            postMessage({ready: true});
        } catch (error) {
            postMessage({fatal: String(error)});
        }
        return;
    }
    const {id, request} = data;
    try {
        py.globals.set('request_json', JSON.stringify(request));
        await py.runPythonAsync('await synthesize(reader, request_json)');
        const wav = py.FS.readFile('/speech.wav');
        postMessage({id, wav}, [wav.buffer]);
    } catch (error) {
        postMessage({id, error: String(error)});
    } finally {
        if (py.FS.analyzePath('/speech.wav').exists) py.FS.unlink('/speech.wav');
        py.globals.delete('request_json');
    }
};
