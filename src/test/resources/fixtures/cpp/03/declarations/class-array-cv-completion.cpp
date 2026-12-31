struct S;
typedef S K[2]; typedef S U[];
extern S s0; extern const S sc; extern volatile S sv; extern const volatile S scv;
extern K k0; extern const K kc; extern volatile K kv; extern const volatile K kcv;
extern U u0; extern const U uc; extern volatile U uv; extern const volatile U ucv;
U* p0; const U* pc; volatile U* pv; const volatile U* pcv;
int before(){
    sizeof(s0); sizeof(sc); sizeof(sv); sizeof(scv);
    sizeof(k0); sizeof(kc); sizeof(kv); sizeof(kcv);
    sizeof(u0); sizeof(uc); sizeof(uv); sizeof(ucv);
    return 0;
}
struct S { int n; };
U* q0; const U* qc; volatile U* qv; const volatile U* qcv;
extern S t0; extern const S tc; extern volatile S tv; extern const volatile S tcv;
extern K l0; extern const K lc; extern volatile K lv; extern const volatile K lcv;
extern U w0; extern const U wc; extern volatile U wv; extern const volatile U wcv;
int after(){
    sizeof(s0); sizeof(sc); sizeof(sv); sizeof(scv);
    sizeof(k0); sizeof(kc); sizeof(kv); sizeof(kcv);
    sizeof(u0); sizeof(uc); sizeof(uv); sizeof(ucv);
    return 0;
}
