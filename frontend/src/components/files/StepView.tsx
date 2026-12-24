import { useEffect, useRef, useState } from 'react'
import {
  AmbientLight,
  Box3,
  BufferAttribute,
  BufferGeometry,
  Color,
  DirectionalLight,
  Group,
  Mesh,
  MeshStandardMaterial,
  PerspectiveCamera,
  Scene,
  Vector3,
  WebGLRenderer,
} from 'three'
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js'
import occtScriptUrl from 'occt-import-js/dist/occt-import-js.js?url'
import occtWasmUrl from 'occt-import-js/dist/occt-import-js.wasm?url'

interface OcctMesh {
  attributes: { position: { array: number[] }; normal?: { array: number[] } }
  index: { array: number[] }
  color?: [number, number, number]
}
interface Occt {
  ReadStepFile(content: Uint8Array, params: null): { success: boolean; meshes: OcctMesh[] }
}
type OcctFactory = (options: { locateFile: (path: string) => string }) => Promise<Occt>

let occt: Promise<Occt> | null = null

/** occt-import-js is an Emscripten bundle: loaded once as a script, with its WebAssembly beside it. */
function loadOcct(): Promise<Occt> {
  occt ??= new Promise<OcctFactory>((resolve, reject) => {
    const script = document.createElement('script')
    script.src = occtScriptUrl
    script.onload = () => resolve((window as unknown as { occtimportjs: OcctFactory }).occtimportjs)
    script.onerror = () => reject(new Error('STEP viewer did not load'))
    document.head.appendChild(script)
  }).then((factory) => factory({ locateFile: () => occtWasmUrl }))
  return occt
}

/** A STEP model in the browser with occt-import-js and three.js (D-40): drag to turn, scroll to zoom. */
export default function StepView({ url }: { url: string }) {
  const container = useRef<HTMLDivElement>(null)
  const [state, setState] = useState<'loading' | 'ready' | 'failed'>('loading')

  useEffect(() => {
    const element = container.current
    if (!element) return
    let live = true
    const renderer = new WebGLRenderer({ antialias: true })
    renderer.setPixelRatio(window.devicePixelRatio)
    renderer.setSize(element.clientWidth, element.clientHeight)
    element.appendChild(renderer.domElement)
    const scene = new Scene()
    scene.background = new Color('#ffffff')
    scene.add(new AmbientLight(0xffffff, 0.6))
    const light = new DirectionalLight(0xffffff, 1.2)
    scene.add(light)
    const camera = new PerspectiveCamera(45, element.clientWidth / element.clientHeight, 0.1, 100000)
    const controls = new OrbitControls(camera, renderer.domElement)
    renderer.setAnimationLoop(() => {
      controls.update()
      light.position.copy(camera.position)
      renderer.render(scene, camera)
    })
    const resize = new ResizeObserver(() => {
      renderer.setSize(element.clientWidth, element.clientHeight)
      camera.aspect = element.clientWidth / Math.max(element.clientHeight, 1)
      camera.updateProjectionMatrix()
    })
    resize.observe(element)

    Promise.all([loadOcct(), fetch(url).then((response) => response.arrayBuffer())])
      .then(([library, bytes]) => {
        const result = library.ReadStepFile(new Uint8Array(bytes), null)
        if (!result.success || result.meshes.length === 0) throw new Error('No shapes')
        const model = new Group()
        for (const mesh of result.meshes) {
          const geometry = new BufferGeometry()
          geometry.setAttribute('position', new BufferAttribute(new Float32Array(mesh.attributes.position.array), 3))
          if (mesh.attributes.normal) {
            geometry.setAttribute('normal', new BufferAttribute(new Float32Array(mesh.attributes.normal.array), 3))
          } else {
            geometry.computeVertexNormals()
          }
          geometry.setIndex(new BufferAttribute(new Uint32Array(mesh.index.array), 1))
          const color = mesh.color ? new Color(...mesh.color) : new Color('#9aa8b2')
          model.add(new Mesh(geometry, new MeshStandardMaterial({ color, metalness: 0.2, roughness: 0.6 })))
        }
        scene.add(model)
        const box = new Box3().setFromObject(model)
        const centre = box.getCenter(new Vector3())
        const size = box.getSize(new Vector3()).length()
        controls.target.copy(centre)
        camera.position.copy(centre).add(new Vector3(size, size * 0.8, size))
        camera.near = size / 1000
        camera.far = size * 100
        camera.updateProjectionMatrix()
        if (live) setState('ready')
      })
      .catch(() => live && setState('failed'))

    return () => {
      live = false
      resize.disconnect()
      renderer.setAnimationLoop(null)
      controls.dispose()
      renderer.dispose()
      element.removeChild(renderer.domElement)
    }
  }, [url])

  return (
    <div className="relative h-full w-full">
      <div ref={container} className="h-full w-full" />
      {state !== 'ready' && (
        <p className="absolute inset-0 flex items-center justify-center text-sm text-muted">
          {state === 'loading' ? 'Loading 3D model…' : 'This model could not be shown. Download it instead.'}
        </p>
      )}
    </div>
  )
}
