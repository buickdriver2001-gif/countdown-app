layout(location = 0) in vec3 aDir;
layout(location = 1) in vec4 aCol;     // colour, size
uniform mat4 uVP;
uniform float uPx;          // pixels per point-size unit
uniform float uDim;         // 0..1: how much the stars are drowned out (a bright sky, a pulse)
out vec3 vCol;
void main() {
    gl_Position = uVP * vec4(aDir * 10.0, 1.0);
    gl_PointSize = max(1.5, aCol.a * uPx);
    vCol = aCol.rgb * (1.0 - uDim);
}
