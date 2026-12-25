import { memo, useEffect, useMemo } from "react";
import {
  BaseEdge, Background, BackgroundVariant, Controls, Handle, MiniMap, Position, ReactFlow, ReactFlowProvider, useReactFlow, useStore, useStoreApi,
  type Edge, type EdgeProps, type Node, type NodeProps,
} from "@xyflow/react";
import type { Person, Tree } from "../api/types";
import { fullName, initials, layoutTree, NODE_H, NODE_W, UNION_SIZE, years } from "../lib/layout";

type PersonData = { person: Person; isMe: boolean; isRoot: boolean; selected: boolean; hit: boolean };
type UnionData = { married: boolean };

const PersonNode = memo(({ data }: NodeProps<Node<PersonData>>) => {
  const p = data.person;
  const g = p.gender.toLowerCase();
  const y = years(p);
  return (
    <div className={`pnode ${g} ${data.isMe ? "me" : ""} ${data.isRoot ? "root" : ""} ${data.selected ? "selected" : ""} ${data.hit ? "hit" : ""} ${p.placeholder ? "placeholder" : ""}`}>
      <Handle type="target" position={Position.Top} />
      <div className={`avatar ${g}`}>{initials(p)}</div>
      <div style={{ minWidth: 0 }}>
        <div className="nm">{fullName(p)}</div>
        {y && <div className="yrs">{y}</div>}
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

/** Draws the path the layout worked out, rather than letting React Flow route its own. */
const FamilyEdge = memo(({ data, style }: EdgeProps<Edge<{ path: string }>>) => <BaseEdge path={data!.path} style={style} />);

const nodeTypes = { person: PersonNode, union: UnionNode };
const edgeTypes = { family: FamilyEdge };

/** Same condition as the "person sheet" rules in styles.css. */
const SHEET = "(max-width: 700px) and (min-height: 481px)";
const SHEET_SHARE = 0.58;
const DRAWER_W = 410;
const TOOLS_H = 64;

/** The part of the canvas not covered by the search bar or an open person panel, in screen pixels. */
function visibleArea(width: number, height: number, panelOpen: boolean) {
  const sheet = matchMedia(SHEET).matches;
  return {
    left: 0, top: TOOLS_H,
    right: panelOpen && !sheet ? Math.max(width - DRAWER_W, width * 0.3) : width,
    bottom: panelOpen && sheet ? height * (1 - SHEET_SHARE) : height,
  };
}

export interface TreeCanvasProps {
  tree: Tree;
  meId: number | null;
  centerId: number | null;
  selectedId: number | null;
  hitId: number | null;
  focusNonce: number;
  onSelect: (id: number | null) => void;
}

function Canvas({ tree, meId, centerId, selectedId, hitId, focusNonce, onSelect }: TreeCanvasProps) {
  const rf = useReactFlow();
  const store = useStoreApi();
  const landscape = useStore((s) => s.width > s.height);
  const layout = useMemo(() => layoutTree(tree), [tree]);

  const nodes: Node[] = useMemo(() => layout.nodes.map((n) =>
    n.kind === "person"
      ? {
          id: n.id, type: "person", position: { x: n.x, y: n.y }, width: NODE_W, height: NODE_H, draggable: false,
          data: { person: n.person, isMe: n.person.id === meId, isRoot: n.person.id === centerId,
            selected: n.person.id === selectedId, hit: n.person.id === hitId },
        }
      : { id: n.id, type: "union", position: { x: n.x, y: n.y }, width: UNION_SIZE, height: UNION_SIZE, draggable: false, selectable: false, data: { married: n.married } },
  ), [layout, meId, centerId, selectedId, hitId]);

  const edges: Edge[] = useMemo(() => layout.edges.map((e) => ({
    id: e.id, source: e.source, target: e.target, type: "family", selectable: false, data: { path: e.path },
    style: e.kind === "couple" ? { stroke: "#d98b7e", strokeWidth: 2 } : { stroke: "#b9ad98", strokeWidth: 2 },
  })), [layout]);

  const flyTo = (id: number | null, zoom: number, onlyIfHidden = false) => {
    const n = layout.nodes.find((x) => x.kind === "person" && x.person.id === id);
    const { width, height, transform: [tx, ty, scale] } = store.getState();
    if (!n || !width) return;
    const area = visibleArea(width, height, selectedId != null);
    if (onlyIfHidden) {
      const x = n.x * scale + tx, y = n.y * scale + ty;
      if (x >= area.left && y >= area.top && x + NODE_W * scale <= area.right && y + NODE_H * scale <= area.bottom) return;
    }
    rf.setCenter(
      n.x + NODE_W / 2 + (width - area.left - area.right) / 2 / zoom,
      n.y + NODE_H / 2 + (height - area.top - area.bottom) / 2 / zoom,
      { zoom, duration: onlyIfHidden ? 350 : 650 });
  };

  // Keep the tapped card in view when its panel opens over it.
  useEffect(() => {
    if (selectedId != null) flyTo(selectedId, rf.getZoom(), true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedId]);

  // Fly to the person being focused (me on load, search result, "view as centre", turning the device).
  useEffect(() => {
    const t = setTimeout(() => flyTo(hitId ?? selectedId ?? centerId, matchMedia("(max-width: 700px)").matches ? 0.8 : 0.95), 60);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [focusNonce, layout, landscape]);

  return (
    <ReactFlow
      nodes={nodes} edges={edges} nodeTypes={nodeTypes} edgeTypes={edgeTypes}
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

