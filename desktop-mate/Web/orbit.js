import * as THREE from "three";
import { GLTFLoader } from "three/addons/loaders/GLTFLoader.js";
import { VRMLoaderPlugin, VRMUtils } from "@pixiv/three-vrm";
const report = (type, value = "") => window.webkit?.messageHandlers?.orbit?.postMessage({type, value});
let renderer, scene, camera, vrm, stage, mode = "idle", mood = "neutral", tint = "#58d9db",
  lookX = 0, lookY = 0, paused = false, start = 0, last = 0, originalMaterials = [];
const loader = new GLTFLoader();
loader.register(parser => new VRMLoaderPlugin(parser));
loader.setCrossOrigin("anonymous");
function init() {
  renderer = new THREE.WebGLRenderer({alpha:true, antialias:true, powerPreference:"low-power"});
  renderer.setClearColor(0, 0); renderer.setPixelRatio(Math.min(devicePixelRatio,1.5));
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  document.body.appendChild(renderer.domElement);
  scene = new THREE.Scene();
  scene.add(new THREE.HemisphereLight(0xffffff, 0x52617c, 2.1));
  const sun = new THREE.DirectionalLight(0xffffff, 2.0); sun.position.set(3,5,4); scene.add(sun);
  camera = new THREE.PerspectiveCamera(29,1,0.01,30);
  camera.position.set(0,0.92,4.4); camera.lookAt(0,0.85,0);
  addEventListener("resize", resize); resize(); requestAnimationFrame(frame);
  report("ready");
}
function resize(){if(!renderer)return; const w=innerWidth,h=innerHeight; renderer.setSize(w,h);camera.aspect=w/h;camera.updateProjectionMatrix();}
function disposeModel(){if(stage){scene.remove(stage);VRMUtils.deepDispose(stage);stage=null;}vrm=null;originalMaterials=[];}
async function load(base64){
  try {
    const raw=atob(base64), bytes=new Uint8Array(raw.length);for(let i=0;i<raw.length;i++)bytes[i]=raw.charCodeAt(i);
    // Native importer rejects external URI references. No remote asset fetches.
    const gltf=await loader.parseAsync(bytes.buffer,"");const next=gltf.userData.vrm;
    if(!next)throw Error("The selected file is not a supported VRM avatar.");
    VRMUtils.rotateVRM0(next);
    disposeModel();
    vrm=next;stage=new THREE.Group();stage.add(vrm.scene);scene.add(stage);
    // Normalize to a 1.7-unit tall stage. Preserve skeleton transforms.
    vrm.scene.updateMatrixWorld(true);
    const box=new THREE.Box3().setFromObject(vrm.scene), size=box.getSize(new THREE.Vector3()), center=box.getCenter(new THREE.Vector3());
    if(!Number.isFinite(size.y)||size.y<0.001)throw Error("Invalid avatar bounds.");
    const scale=1.7/size.y;vrm.scene.scale.multiplyScalar(scale);
    vrm.scene.position.x-=center.x*scale;vrm.scene.position.y-=box.min.y*scale;vrm.scene.position.z-=center.z*scale;
    vrm.scene.traverse(o=>{if(o.isMesh){o.frustumCulled=false;for(const m of [].concat(o.material||[])){if(m.color)originalMaterials.push([m,m.color.clone()]);}}});
    mode="idle";start=performance.now();report("loaded");
  } catch(e){disposeModel();report("error",String(e).slice(0,250));}
}
function bone(name,x=0,y=0,z=0){const n=vrm?.humanoid?.getNormalizedBoneNode(name);if(n)n.rotation.set(x,y,z);}
function expression(name,value){try{vrm?.expressionManager?.setValue(name,value);}catch{}}
function pose(t){
  const walking=mode==="walk", dancing=mode==="dance", seated=mode==="sit"||mode==="sleep";
  const swing=walking?Math.sin(t*10)*0.50:dancing?Math.sin(t*7)*0.30:0;
  bone("hips",0,0,dancing?Math.sin(t*7)*.12:0);
  bone("spine",seated?.12:Math.sin(t*2)*.03,0,0);
  bone("head",-lookY*.18,lookX*.18,mode==="pat"?.15:mode==="poke"?-.18:0);
  bone("leftUpperArm",0,0, -1.12 + (mode==="drag"?.7:dancing?Math.sin(t*7)*.55:0));
  bone("rightUpperArm",0,0, 1.12 - (mode==="drag"?.7:dancing?Math.cos(t*7)*.55:0));
  bone("leftUpperLeg",seated?-1.42:swing,0,0);
  bone("rightUpperLeg",seated?-1.42:-swing,0,0);
  bone("leftLowerLeg",seated?1.25:Math.max(0,-swing)*.55,0,0);
  bone("rightLowerLeg",seated?1.25:Math.max(0,swing)*.55,0,0);
  bone("leftLowerArm",0,0,mode==="pat"?-.35:0);bone("rightLowerArm",0,0,mode==="pat"?.35:0);
  stage.position.y=mode==="jump"?Math.max(0,Math.sin(t*5)*.12):walking?Math.abs(Math.sin(t*10))*.035:seated?-.45:Math.sin(t*2)*.012;
  stage.rotation.z=mode==="fall"?.1:dancing?Math.sin(t*7)*.08:0;
  const blink=mode==="sleep"?1:Math.max(0,1-Math.abs((t%4.8)-4.55)*12);
  expression("blink",blink);
  for(const k of ["happy","relaxed","surprised","angry","sad"]){expression(k,k===mood?.8:0);}
}
function frame(ms){
  requestAnimationFrame(frame);
  if(paused || ms-last<1000/24)return;
  const dt=Math.min(.05,(ms-last)/1000||.016);last=ms;
  if(vrm){pose((ms-start)/1000);vrm.update(dt);}
  renderer.render(scene,camera);
}
window.Orbit = {
  load,
  state(s){if(s!==mode){mode=s;start=performance.now();}},
  mood(s){mood=s;},
  look(x,y){lookX=Math.max(-1,Math.min(1,x));lookY=Math.max(-1,Math.min(1,y));},
  pause(v){paused=v;},
  color(hex){tint=hex;try{const c=new THREE.Color(tint);for(const [mat,base] of originalMaterials){mat.color.copy(base).lerp(c,.24);}}catch{}},
  clear(){disposeModel();}
};
try{init();}catch(e){report("error",String(e));}
