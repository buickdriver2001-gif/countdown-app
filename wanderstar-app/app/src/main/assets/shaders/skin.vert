// Animals with bones (made models): each vertex moved by up to four bones, then placed like any model. Gives what
// ship.vert gives, so ship.frag (and depth.frag, for shadows) draw them as they draw everything else.
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNrm;
layout(location = 2) in vec3 aCol;
layout(location = 3) in vec3 aMat;     // metal, roughness, glow
layout(location = 5) in vec4 aBone;    // which bones (as numbers)
layout(location = 6) in vec4 aWeight;  // how much each
uniform mat4 uVP;
uniform mat4 uModel;
uniform vec4 uBones[144];              // per bone, three rows of a 3x4 matrix (up to 48 bones)
uniform vec3 uTint;                    // the species' colouring
uniform float uTintAmt;
out vec3 vCam;
out vec3 vNrm;
out vec3 vObj;
out vec3 vCol;
out vec3 vMat;
out vec2 vUv;
void main() {
    vec4 p = vec4(aPos, 1.0);
    vec3 sp = vec3(0.0);
    vec3 sn = vec3(0.0);
    for (int k = 0; k < 4; k++) {
        float w = aWeight[k];
        if (w <= 0.0) continue;
        int b = int(aBone[k] + 0.5) * 3;
        vec4 r0 = uBones[b], r1 = uBones[b + 1], r2 = uBones[b + 2];
        sp += w * vec3(dot(r0, p), dot(r1, p), dot(r2, p));
        sn += w * vec3(dot(r0.xyz, aNrm), dot(r1.xyz, aNrm), dot(r2.xyz, aNrm));
    }
    vec4 w = uModel * vec4(sp, 1.0);
    vCam = w.xyz;
    vNrm = mat3(uModel) * sn;
    vObj = sp;
    vCol = aCol * mix(vec3(1.0), uTint, uTintAmt);
    vMat = aMat;
    vUv = vec2(0.0);
    gl_Position = uVP * w;
}
