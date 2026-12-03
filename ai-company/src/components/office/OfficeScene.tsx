"use client";

import { createContext, useContext } from "react";
import { Canvas, useFrame, useThree, type ThreeEvent } from "@react-three/fiber";
import { Html, OrbitControls } from "@react-three/drei";
import { useMemo, useRef, useState, useEffect } from "react";
import * as THREE from "three";
import type { OrbitControls as OrbitControlsImpl } from "three-stdlib";
import { AGENTS, CEO_DESK, DEPARTMENTS, MEETING_ROOM } from "@/lib/company/org";

export interface OfficeAgent {
  id: string;
  name: string;
  title: string;
  departmentId: string;
  isManager: boolean;
  status: string;
  currentActivity: string | null;
  avatarColor: string;
  performanceScore: number;
  currentTask: { id: number; title: string; progress: number; status: string } | null;
}

export interface Focus {
  x: number;
  z: number;
  dist: number;
  key: number;
}

const FLOOR = { cx: 2, cz: -1, w: 54, d: 32 };
const LOUNGE = { x: 22, z: 6 };
const STATUS_HEX: Record<string, string> = { working: "#34d399", idle: "#94a3b8", in_meeting: "#a78bfa", offline: "#475569" };

/* ── Layout helpers ─────────────────────────────────────────────────── */

/** Phone-sized screens: hide room labels and show employee name tags only on tap, so labels do not pile up. */
const CompactCtx = createContext(false);

function seatFor(id: string) {
  const d = AGENTS.find((a) => a.id === id)!.desk;
  return new THREE.Vector3(d.x, 0, d.z + 0.85);
}

function meetingSeat(index: number) {
  const n = 10;
  const ang = (index / n) * Math.PI * 2;
  return new THREE.Vector3(MEETING_ROOM.x + Math.cos(ang) * 2.7, 0, MEETING_ROOM.z + Math.sin(ang) * 1.55);
}

function loungeSpot(index: number) {
  const ang = index * 2.1;
  return new THREE.Vector3(LOUNGE.x + Math.cos(ang) * 1.8, 0, LOUNGE.z + Math.sin(ang) * 1.8);
}

function hash(s: string) {
  let h = 0;
  for (let i = 0; i < s.length; i++) h = (h * 31 + s.charCodeAt(i)) | 0;
  return Math.abs(h);
}

/** Managers periodically walk over to a team member (visual coordination). */
function teamVisitTarget(agent: OfficeAgent, all: OfficeAgent[], t: number): THREE.Vector3 | null {
  if (!agent.isManager || agent.status !== "working") return null;
  const team =
    agent.id === "coo"
      ? all.filter((a) => a.isManager && a.id !== "coo" && a.status !== "in_meeting")
      : all.filter((a) => a.departmentId === agent.departmentId && !a.isManager && a.status !== "in_meeting");
  if (!team.length) return null;
  const cycle = 34;
  const phase = (t + (hash(agent.id) % cycle)) % cycle;
  if (phase > 9) return null;
  const mate = team[Math.floor((t + hash(agent.id)) / cycle) % team.length];
  const d = AGENTS.find((a) => a.id === mate.id)!.desk;
  return new THREE.Vector3(d.x + 1.05, 0, d.z + 1.2);
}

/* ── Furniture ──────────────────────────────────────────────────────── */

function Desk({ x, z, color, active, big = false }: { x: number; z: number; color: string; active: boolean; big?: boolean }) {
  const screen = useRef<THREE.MeshStandardMaterial>(null);
  useFrame(({ clock }) => {
    if (screen.current) screen.current.emissiveIntensity = active ? 0.9 + Math.sin(clock.elapsedTime * 3 + x) * 0.25 : 0.12;
  });
  const w = big ? 2.4 : 1.6;
  return (
    <group position={[x, 0, z]}>
      <mesh position={[0, 0.74, 0]} castShadow receiveShadow>
        <boxGeometry args={[w, 0.06, 0.85]} />
        <meshStandardMaterial color={big ? "#3b2f22" : "#d6d3d1"} roughness={0.6} />
      </mesh>
      {[-1, 1].map((sx) => (
        <mesh key={sx} position={[sx * (w / 2 - 0.06), 0.37, 0]} castShadow>
          <boxGeometry args={[0.05, 0.74, 0.8]} />
          <meshStandardMaterial color="#64748b" metalness={0.4} roughness={0.5} />
        </mesh>
      ))}
      <mesh position={[0, 1.07, -0.25]} castShadow>
        <boxGeometry args={[0.72, 0.44, 0.04]} />
        <meshStandardMaterial color="#0f172a" />
      </mesh>
      <mesh position={[0, 1.07, -0.226]}>
        <planeGeometry args={[0.66, 0.38]} />
        <meshStandardMaterial ref={screen} color="#0b1220" emissive={color} emissiveIntensity={0.5} />
      </mesh>
      <mesh position={[0, 0.83, -0.25]}>
        <boxGeometry args={[0.06, 0.16, 0.06]} />
        <meshStandardMaterial color="#334155" />
      </mesh>
      <mesh position={[0, 0.78, 0.12]}>
        <boxGeometry args={[0.45, 0.02, 0.15]} />
        <meshStandardMaterial color="#1e293b" />
      </mesh>
      {/* chair */}
      <group position={[0, 0, 0.85]}>
        <mesh position={[0, 0.45, 0]} castShadow>
          <boxGeometry args={[0.5, 0.08, 0.5]} />
          <meshStandardMaterial color="#1f2937" />
        </mesh>
        <mesh position={[0, 0.8, 0.24]} castShadow>
          <boxGeometry args={[0.5, 0.6, 0.06]} />
          <meshStandardMaterial color="#1f2937" />
        </mesh>
        <mesh position={[0, 0.22, 0]}>
          <cylinderGeometry args={[0.04, 0.04, 0.44]} />
          <meshStandardMaterial color="#475569" metalness={0.6} />
        </mesh>
      </group>
    </group>
  );
}

function Zone({ id, name, color, zone, working, total, onFocus }: { id: string; name: string; color: string; zone: { x: number; z: number; w: number; d: number }; working: number; total: number; onFocus: () => void }) {
  const wallMat = useMemo(() => new THREE.MeshStandardMaterial({ color, transparent: true, opacity: 0.35, roughness: 0.3 }), [color]);
  const h = 0.55;
  const compact = useContext(CompactCtx);
  return (
    <group>
      <mesh rotation-x={-Math.PI / 2} position={[zone.x, 0.012, zone.z]} receiveShadow>
        <planeGeometry args={[zone.w, zone.d]} />
        <meshStandardMaterial color={color} transparent opacity={0.09} />
      </mesh>
      {/* back wall + side walls (front left open) */}
      <mesh position={[zone.x, h / 2, zone.z - zone.d / 2]} material={wallMat}>
        <boxGeometry args={[zone.w, h, 0.08]} />
      </mesh>
      <mesh position={[zone.x - zone.w / 2, h / 2, zone.z]} material={wallMat}>
        <boxGeometry args={[0.08, h, zone.d]} />
      </mesh>
      <mesh position={[zone.x + zone.w / 2, h / 2, zone.z]} material={wallMat}>
        <boxGeometry args={[0.08, h, zone.d]} />
      </mesh>
      {!compact && <Html position={[zone.x, 1.9, zone.z - zone.d / 2]} center distanceFactor={26} zIndexRange={[10, 0]}>
        <button
          onClick={onFocus}
          className="pointer-events-auto whitespace-nowrap rounded-full border px-3 py-1 text-[13px] font-semibold text-white shadow-lg backdrop-blur"
          style={{ background: `${color}33`, borderColor: `${color}88` }}
          data-zone={id}
        >
          {name} <span className="font-normal text-white/70">· {working}/{total} active</span>
        </button>
      </Html>}
    </group>
  );
}

function CeoOffice() {
  const glass = useMemo(() => new THREE.MeshPhysicalMaterial({ color: "#bfdbfe", transparent: true, opacity: 0.16, roughness: 0.05, metalness: 0.1 }), []);
  return (
    <group>
      <mesh position={[0.6, 1.2, -11]} material={glass}>
        <boxGeometry args={[0.06, 2.4, 6]} />
      </mesh>
      <mesh position={[3, 1.2, -8.05]} material={glass}>
        <boxGeometry args={[3.6, 2.4, 0.06]} />
      </mesh>
      <Desk x={CEO_DESK.x} z={CEO_DESK.z} color="#f59e0b" active big />
      {/* CEO presence marker */}
      <group position={[CEO_DESK.x, 0, CEO_DESK.z + 0.85]}>
        <mesh position={[0, 1.05, 0]}>
          <capsuleGeometry args={[0.23, 0.55, 6, 12]} />
          <meshStandardMaterial color="#f59e0b" metalness={0.3} roughness={0.4} />
        </mesh>
        <mesh position={[0, 1.62, 0]}>
          <sphereGeometry args={[0.2, 20, 20]} />
          <meshStandardMaterial color="#fde68a" />
        </mesh>
        <Html position={[0, 2.15, 0]} center distanceFactor={18}>
          <div className="whitespace-nowrap rounded-full bg-amber-500/90 px-2 py-0.5 text-[11px] font-bold text-ink-950 shadow">👑 You — Founder & CEO</div>
        </Html>
      </group>
      {/* sofa */}
      <mesh position={[5.6, 0.3, -9.6]} castShadow>
        <boxGeometry args={[1.8, 0.6, 0.8]} />
        <meshStandardMaterial color="#7c2d12" />
      </mesh>
      {/* plant */}
      <mesh position={[6.4, 0.45, -13.4]}>
        <cylinderGeometry args={[0.25, 0.2, 0.5]} />
        <meshStandardMaterial color="#78350f" />
      </mesh>
      <mesh position={[6.4, 1.05, -13.4]}>
        <sphereGeometry args={[0.45, 12, 12]} />
        <meshStandardMaterial color="#15803d" />
      </mesh>
    </group>
  );
}

function MeetingRoom({ active, onFocus }: { active: boolean; onFocus: () => void }) {
  const glass = useMemo(() => new THREE.MeshPhysicalMaterial({ color: "#c4b5fd", transparent: true, opacity: 0.14, roughness: 0.05 }), []);
  const { x, z, w, d } = MEETING_ROOM;
  const compact = useContext(CompactCtx);
  return (
    <group>
      <mesh rotation-x={-Math.PI / 2} position={[x, 0.012, z]}>
        <planeGeometry args={[w, d]} />
        <meshStandardMaterial color="#8b5cf6" transparent opacity={active ? 0.22 : 0.1} />
      </mesh>
      <mesh position={[x + w / 2, 1.2, z]} material={glass}>
        <boxGeometry args={[0.06, 2.4, d]} />
      </mesh>
      <mesh position={[x - 1, 1.2, z + d / 2]} material={glass}>
        <boxGeometry args={[w - 2, 2.4, 0.06]} />
      </mesh>
      <mesh position={[x, 0.74, z]} scale={[1, 1, 0.55]} castShadow receiveShadow>
        <cylinderGeometry args={[2, 2, 0.08, 40]} />
        <meshStandardMaterial color="#e7e5e4" roughness={0.4} />
      </mesh>
      <mesh position={[x, 0.37, z]}>
        <cylinderGeometry args={[0.15, 0.3, 0.74]} />
        <meshStandardMaterial color="#475569" />
      </mesh>
      {/* screen */}
      <mesh position={[x, 1.5, z - d / 2 + 0.1]}>
        <boxGeometry args={[3, 1.6, 0.06]} />
        <meshStandardMaterial color="#020617" emissive={active ? "#7c3aed" : "#1e1b4b"} emissiveIntensity={active ? 0.6 : 0.2} />
      </mesh>
      {!compact && <Html position={[x, 2.6, z - d / 2]} center distanceFactor={24}>
        <button onClick={onFocus} className="pointer-events-auto whitespace-nowrap rounded-full border border-violet-400/60 bg-violet-500/30 px-3 py-1 text-[13px] font-semibold text-white shadow-lg backdrop-blur">
          Meeting Room {active ? "· in session" : ""}
        </button>
      </Html>}
    </group>
  );
}

function Lounge() {
  const compact = useContext(CompactCtx);
  return (
    <group position={[LOUNGE.x, 0, LOUNGE.z]}>
      <mesh rotation-x={-Math.PI / 2} position={[0, 0.011, 0]}>
        <circleGeometry args={[3, 40]} />
        <meshStandardMaterial color="#f97316" transparent opacity={0.07} />
      </mesh>
      <mesh position={[0, 0.5, 0]} castShadow>
        <cylinderGeometry args={[0.6, 0.6, 0.06, 24]} />
        <meshStandardMaterial color="#a8a29e" />
      </mesh>
      <mesh position={[0, 0.25, 0]}>
        <cylinderGeometry args={[0.08, 0.08, 0.5]} />
        <meshStandardMaterial color="#57534e" />
      </mesh>
      <mesh position={[2.4, 0.6, -2.2]} castShadow>
        <boxGeometry args={[1.2, 1.2, 0.6]} />
        <meshStandardMaterial color="#292524" />
      </mesh>
      {!compact && (
        <Html position={[0, 1.4, -2.6]} center distanceFactor={24}>
          <div className="whitespace-nowrap rounded-full border border-orange-400/50 bg-orange-500/20 px-3 py-1 text-[12px] font-semibold text-orange-100">☕ Lounge</div>
        </Html>
      )}
    </group>
  );
}

/* ── Avatar ─────────────────────────────────────────────────────────── */

function Avatar3D({
  agent, all, meetingIndex, idleIndex, selected, onSelect, inMeetingCall,
}: {
  agent: OfficeAgent;
  all: OfficeAgent[];
  meetingIndex: number;
  idleIndex: number;
  selected: boolean;
  onSelect: (id: string) => void;
  inMeetingCall: boolean;
}) {
  const group = useRef<THREE.Group>(null);
  const body = useRef<THREE.Group>(null);
  const indicator = useRef<THREE.Mesh>(null);
  const [hover, setHover] = useState(false);
  const pos = useRef(seatFor(agent.id).clone());
  const moving = useRef(false);
  const color = agent.avatarColor;
  const compact = useContext(CompactCtx);

  useFrame(({ clock }, dt) => {
    const t = clock.elapsedTime;
    let target: THREE.Vector3;
    let faceAtRest = Math.PI; // facing the desk (−z)
    if (agent.status === "in_meeting") {
      target = meetingSeat(meetingIndex);
      faceAtRest = Math.atan2(MEETING_ROOM.x - target.x, MEETING_ROOM.z - target.z);
    } else if (agent.status === "idle") {
      target = loungeSpot(idleIndex);
      faceAtRest = Math.atan2(LOUNGE.x - target.x, LOUNGE.z - target.z);
    } else {
      const visit = teamVisitTarget(agent, all, t);
      target = visit ?? seatFor(agent.id);
      if (visit) faceAtRest = -Math.PI / 2 - 0.4;
    }
    const delta = target.clone().sub(pos.current);
    const dist = delta.length();
    const step = Math.min(dist, 2.4 * dt);
    moving.current = dist > 0.05;
    if (moving.current) pos.current.add(delta.normalize().multiplyScalar(step));
    if (group.current) {
      group.current.position.set(pos.current.x, 0, pos.current.z);
      const wantRot = moving.current ? Math.atan2(delta.x, delta.z) : faceAtRest;
      const cur = group.current.rotation.y;
      let diff = wantRot - cur;
      diff = Math.atan2(Math.sin(diff), Math.cos(diff));
      group.current.rotation.y = cur + diff * Math.min(1, dt * 8);
    }
    if (body.current) {
      const atDesk = !moving.current && agent.status === "working";
      body.current.position.y = moving.current ? Math.abs(Math.sin(t * 9)) * 0.08 : atDesk ? -0.28 + Math.sin(t * 6 + hash(agent.id)) * 0.012 : 0;
      body.current.rotation.x = atDesk ? 0.08 + Math.sin(t * 2.2 + hash(agent.id)) * 0.04 : 0;
    }
    if (indicator.current) {
      const s = 1 + Math.sin(t * 4 + hash(agent.id)) * 0.18;
      indicator.current.scale.setScalar(s);
    }
  });

  const click = (e: ThreeEvent<MouseEvent>) => {
    e.stopPropagation();
    onSelect(agent.id);
  };

  return (
    <group ref={group}>
      {(selected || hover) && (
        <mesh rotation-x={-Math.PI / 2} position={[0, 0.02, 0]}>
          <ringGeometry args={[0.45, 0.6, 40]} />
          <meshBasicMaterial color={selected ? "#fbbf24" : "#ffffff"} transparent opacity={selected ? 0.9 : 0.4} />
        </mesh>
      )}
      <group
        ref={body}
        onClick={click}
        onPointerOver={(e) => {
          e.stopPropagation();
          setHover(true);
          document.body.style.cursor = "pointer";
        }}
        onPointerOut={() => {
          setHover(false);
          document.body.style.cursor = "";
        }}
      >
        <mesh position={[0, 0.95, 0]} castShadow>
          <capsuleGeometry args={[0.22, 0.5, 6, 14]} />
          <meshStandardMaterial color={color} roughness={0.45} emissive={selected ? color : "#000"} emissiveIntensity={selected ? 0.25 : 0} />
        </mesh>
        <mesh position={[0, 1.5, 0]} castShadow>
          <sphereGeometry args={[0.19, 24, 24]} />
          <meshStandardMaterial color="#f1d3b3" roughness={0.6} />
        </mesh>
        {/* face direction (eyes) */}
        {[-0.07, 0.07].map((ex) => (
          <mesh key={ex} position={[ex, 1.53, 0.17]}>
            <sphereGeometry args={[0.025, 8, 8]} />
            <meshBasicMaterial color="#0f172a" />
          </mesh>
        ))}
        {agent.isManager && (
          <mesh position={[0, 1.66, 0]}>
            <cylinderGeometry args={[0.2, 0.2, 0.05, 20]} />
            <meshStandardMaterial color={color} metalness={0.5} />
          </mesh>
        )}
        {/* status indicator */}
        <mesh ref={indicator} position={[0, 1.98, 0]}>
          <sphereGeometry args={[0.07, 12, 12]} />
          <meshBasicMaterial color={STATUS_HEX[agent.status] ?? "#94a3b8"} />
        </mesh>
      </group>
      {(!compact || selected || hover || inMeetingCall) && <Html position={[0, 2.35, 0]} center distanceFactor={17} zIndexRange={[20, 10]}>
        <div className="pointer-events-none flex flex-col items-center gap-1">
          {(selected || hover) && agent.currentActivity && (
            <div className="max-w-[220px] rounded-lg border border-white/15 bg-ink-950/90 px-2.5 py-1.5 text-center text-[11px] leading-snug text-slate-200 shadow-xl">
              💬 {agent.currentActivity}
              {agent.currentTask && <div className="mt-0.5 text-[10px] text-slate-400">Task: {agent.currentTask.title.slice(0, 48)} · {agent.currentTask.progress}%</div>}
            </div>
          )}
          <div className={`whitespace-nowrap rounded-full px-2 py-0.5 text-[11px] font-semibold shadow ${selected ? "bg-amber-400 text-ink-950" : inMeetingCall ? "bg-violet-500 text-white" : "bg-ink-950/80 text-white"}`}>
            {agent.name.split(" ")[0]} <span className="font-normal opacity-70">· {agent.title.split(" /")[0].replace(" Manager", " Mgr")}</span>
          </div>
        </div>
      </Html>}
    </group>
  );
}

/* ── Camera rig ─────────────────────────────────────────────────────── */

function CameraRig({ focus }: { focus: Focus }) {
  const { camera, controls } = useThree() as unknown as { camera: THREE.PerspectiveCamera; controls: OrbitControlsImpl | null };
  const until = useRef(0);
  useEffect(() => {
    until.current = performance.now() + 1400;
  }, [focus.key]);
  useFrame(() => {
    if (!controls || performance.now() > until.current) return;
    const target = new THREE.Vector3(focus.x, 0.8, focus.z);
    controls.target.lerp(target, 0.08);
    const desired = new THREE.Vector3(focus.x + focus.dist * 0.45, focus.dist * 0.85, focus.z + focus.dist);
    camera.position.lerp(desired, 0.08);
    controls.update();
  });
  return null;
}

/* ── Scene ──────────────────────────────────────────────────────────── */

export default function OfficeScene({
  agents, selectedId, onSelect, focus, setFocus, meetingCall, compact = false,
}: {
  agents: OfficeAgent[];
  selectedId: string | null;
  onSelect: (id: string | null) => void;
  focus: Focus;
  setFocus: (f: Omit<Focus, "key">) => void;
  meetingCall: string[];
  compact?: boolean;
}) {
  const inMeeting = agents.filter((a) => a.status === "in_meeting");
  const idle = agents.filter((a) => a.status === "idle");
  return (
    <Canvas
      shadows
      dpr={[1, 1.75]}
      camera={{ position: [6, 24, 22], fov: 45, near: 0.1, far: 300 }}
      onPointerMissed={() => onSelect(null)}
      gl={{ antialias: true, preserveDrawingBuffer: true }}
    >
      <CompactCtx.Provider value={compact}>
      <color attach="background" args={["#060a13"]} />
      <fog attach="fog" args={["#060a13", 45, 110]} />
      <hemisphereLight args={["#dbeafe", "#0f172a", 0.75]} />
      <ambientLight intensity={0.25} />
      <directionalLight
        position={[14, 26, 12]}
        intensity={1.4}
        castShadow
        shadow-mapSize={[2048, 2048]}
        shadow-camera-left={-34}
        shadow-camera-right={34}
        shadow-camera-top={24}
        shadow-camera-bottom={-24}
      />
      <pointLight position={[CEO_DESK.x, 3, CEO_DESK.z]} intensity={8} distance={8} color="#fbbf24" />

      {/* floor */}
      <mesh rotation-x={-Math.PI / 2} position={[FLOOR.cx, 0, FLOOR.cz]} receiveShadow onClick={() => onSelect(null)}>
        <planeGeometry args={[FLOOR.w, FLOOR.d]} />
        <meshStandardMaterial color="#1e2638" roughness={0.9} />
      </mesh>
      <gridHelper args={[54, 54, "#2b3650", "#222b3f"]} position={[FLOOR.cx, 0.005, FLOOR.cz]} />
      {/* outer walls */}
      <mesh position={[FLOOR.cx, 1.4, FLOOR.cz - FLOOR.d / 2]} receiveShadow>
        <boxGeometry args={[FLOOR.w, 2.8, 0.2]} />
        <meshStandardMaterial color="#273248" />
      </mesh>
      <mesh position={[FLOOR.cx - FLOOR.w / 2, 1.4, FLOOR.cz]} receiveShadow>
        <boxGeometry args={[0.2, 2.8, FLOOR.d]} />
        <meshStandardMaterial color="#273248" />
      </mesh>
      {!compact && (
        <Html position={[FLOOR.cx, 2.4, FLOOR.cz - FLOOR.d / 2 + 0.2]} center distanceFactor={34}>
          <div className="whitespace-nowrap text-[22px] font-black tracking-[0.3em] text-white/25">AI COMPANY HQ</div>
        </Html>
      )}

      {DEPARTMENTS.map((d) => {
        const staff = agents.filter((a) => a.departmentId === d.id);
        return (
          <Zone
            key={d.id}
            id={d.id}
            name={d.name}
            color={d.color}
            zone={d.zone}
            working={staff.filter((a) => a.status === "working").length}
            total={staff.length}
            onFocus={() => setFocus({ x: d.zone.x, z: d.zone.z, dist: 11 })}
          />
        );
      })}
      <CeoOffice />
      <MeetingRoom active={inMeeting.length > 0} onFocus={() => setFocus({ x: MEETING_ROOM.x, z: MEETING_ROOM.z, dist: 10 })} />
      <Lounge />

      {AGENTS.map((a) => {
        const live = agents.find((x) => x.id === a.id);
        return <Desk key={a.id} x={a.desk.x} z={a.desk.z} color={a.avatarColor} active={live?.status === "working"} />;
      })}

      {agents.map((a) => (
        <Avatar3D
          key={a.id}
          agent={a}
          all={agents}
          meetingIndex={Math.max(0, inMeeting.findIndex((m) => m.id === a.id))}
          idleIndex={Math.max(0, idle.findIndex((m) => m.id === a.id))}
          selected={selectedId === a.id}
          onSelect={onSelect}
          inMeetingCall={meetingCall.includes(a.id)}
        />
      ))}

      <OrbitControls
        makeDefault
        enableDamping
        dampingFactor={0.08}
        maxPolarAngle={Math.PI / 2.15}
        minDistance={4}
        maxDistance={70}
        target={[2, 0, -1]}
      />
      <CameraRig focus={focus} />
      </CompactCtx.Provider>
    </Canvas>
  );
}
