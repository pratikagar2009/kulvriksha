import { memo, useEffect, useMemo } from "react";
import {
  Background, BackgroundVariant, Controls, Handle, MiniMap, Position, ReactFlow, ReactFlowProvider, useReactFlow,
  type Edge, type Node, type NodeProps,
} from "@xyflow/react";
import type { Person, Tree } from "../api/types";
import type { Kin } from "../lib/kinship";
import { fullName, initials, layoutTree, NODE_H, NODE_W, UNION_SIZE, years } from "../lib/layout";

type PersonData = { person: Person; kin?: Kin; isMe: boolean; isRoot: boolean; selected: boolean; hit: boolean };
type UnionData = { married: boolean };

const PersonNode = memo(({ data }: NodeProps<Node<PersonData>>) => {
  const p = data.person;
  const g = p.gender.toLowerCase();
  const dead = p.living === false;
  const y = years(p);
  return (
    <div className={`pnode ${g} ${data.isMe ? "me" : ""} ${data.isRoot ? "root" : ""} ${data.selected ? "selected" : ""} ${data.hit ? "hit" : ""} ${dead ? "dead" : ""} ${p.placeholder ? "placeholder" : ""}`}
      title={data.kin?.en}>
      <Handle type="target" position={Position.Top} />
      <div className={`avatar ${g} ${dead ? "dead" : ""}`}>
        {initials(p)}
        {p.living === true && <span className="dot" title="Living" />}
      </div>
      <div style={{ minWidth: 0 }}>
        <div className="nm">{dead && <span lang="hi">स्व. </span>}{fullName(p)}</div>
        <div className="rel">
          {data.kin && <b>{data.isMe ? "You" : data.kin.hi || data.kin.en}</b>}
          {y && <> · {y}</>}
        </div>
      </div>
      <Handle type="source" position={Position.Bottom} />
    </div>
  );
});

const UnionNode = memo(({ data }: NodeProps<Node<UnionData>>) => (
  <div className={`unode ${data.married ? "" : "single"}`}>
    <Handle type="target" position={Position.Top} />
    {data.married ? "❤" : "•"}
    <Handle type="source" position={Position.Bottom} />
  </div>
));

const nodeTypes = { person: PersonNode, union: UnionNode };

export interface TreeCanvasProps {
  tree: Tree;
  kin: Map<number, Kin>;
  meId: number | null;
  centerId: number | null;
  selectedId: number | null;
  hitId: number | null;
  focusNonce: number;
  onSelect: (id: number | null) => void;
}

function Canvas({ tree, kin, meId, centerId, selectedId, hitId, focusNonce, onSelect }: TreeCanvasProps) {
  const rf = useReactFlow();
  const layout = useMemo(() => layoutTree(tree), [tree]);

  const nodes: Node[] = useMemo(() => layout.nodes.map((n) =>
    n.kind === "person"
      ? {
          id: n.id, type: "person", position: { x: n.x, y: n.y }, width: NODE_W, height: NODE_H, draggable: false,
          data: { person: n.person, kin: kin.get(n.person.id), isMe: n.person.id === meId, isRoot: n.person.id === centerId,
            selected: n.person.id === selectedId, hit: n.person.id === hitId },
        }
      : { id: n.id, type: "union", position: { x: n.x, y: n.y }, width: UNION_SIZE, height: UNION_SIZE, draggable: false, selectable: false, data: { married: n.married } },
  ), [layout, kin, meId, centerId, selectedId, hitId]);

  const edges: Edge[] = useMemo(() => layout.edges.map((e) => ({
    id: e.id, source: e.source, target: e.target, type: "smoothstep", selectable: false,
    style: e.kind === "toUnion" ? { stroke: "#d98b7e", strokeWidth: 2 } : { stroke: "#b9ad98", strokeWidth: 2 },
  })), [layout]);

  // Fly to the person being focused (me on load, search result, "view as centre").
  useEffect(() => {
    const target = hitId ?? selectedId ?? centerId;
    const n = layout.nodes.find((x) => x.kind === "person" && x.person.id === target);
    if (!n) return;
    const t = setTimeout(() => rf.setCenter(n.x + NODE_W / 2 + (selectedId ? 180 : 0), n.y + NODE_H / 2, { zoom: 0.95, duration: 650 }), 60);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [focusNonce, layout]);

  return (
    <ReactFlow
      nodes={nodes} edges={edges} nodeTypes={nodeTypes}
      onNodeClick={(_, n) => n.type === "person" && onSelect(Number(n.id.slice(1)))}
      onPaneClick={() => onSelect(null)}
      minZoom={0.15} maxZoom={2.2} nodesConnectable={false} panOnScroll={false} zoomOnScroll
      proOptions={{ hideAttribution: true }}
    >
      <Background variant={BackgroundVariant.Dots} gap={22} size={1.4} color="#e0d4bf" />
      <Controls showInteractive={false} position="bottom-left" />
      <MiniMap pannable zoomable position="bottom-right"
        nodeColor={(n) => (n.type === "union" ? "transparent" : (n.data as PersonData).person.gender === "MALE" ? "#0f9d9a" : (n.data as PersonData).person.gender === "FEMALE" ? "#ff7f6e" : "#7a869a")}
        nodeBorderRadius={8} maskColor="rgba(250,247,242,.7)" />
    </ReactFlow>
  );
}

export function TreeCanvas(props: TreeCanvasProps) {
  return (
    <ReactFlowProvider>
      <Canvas {...props} />
    </ReactFlowProvider>
  );
}

