typedef int T;
void f(int *x) {
    new (T);
    new (int*);
    new (T)(1);
    new (T)();
    new (const T *)(0);
    new (T*)(x);
    new (int (*)[3]);
    new (int[3]);
    new (T)(1+2);
}
