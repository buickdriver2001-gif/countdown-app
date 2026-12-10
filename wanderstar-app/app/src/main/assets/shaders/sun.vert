layout(location = 0) in vec2 aCorner;
uniform mat4 uVP;
uniform vec3 uPos;          // the sun's centre, camera-relative (scaled down to sit inside the view)
uniform vec3 uRight;
uniform vec3 uUp;
uniform float uSize;        // half-size of the drawn square (with its glow)
out vec2 vUV;
void main() {
    vUV = aCorner;
    vec3 p = uPos + (uRight * aCorner.x + uUp * aCorner.y) * uSize;
    gl_Position = uVP * vec4(p, 1.0);
}
