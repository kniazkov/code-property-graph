struct S;
typedef S K[2]; typedef S U[];
extern S s0; extern const S sc; extern volatile S sv; extern const volatile S scv;
extern K k0; extern const K kc; extern volatile K kv; extern const volatile K kcv;
U* p0; const U* pc; volatile U* pv; const volatile U* pcv;
struct S { int n; };
int main() {
    return sizeof(s0)==sizeof(sc) && sizeof(s0)==sizeof(sv) && sizeof(s0)==sizeof(scv)
        && sizeof(k0)==sizeof(kc) && sizeof(k0)==sizeof(kv) && sizeof(k0)==sizeof(kcv)
        && sizeof(p0)==sizeof(pc) && sizeof(p0)==sizeof(pv) && sizeof(p0)==sizeof(pcv) ? 0 : 1;
}
