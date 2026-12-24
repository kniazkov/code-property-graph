typedef int T;
int g(){return 1;}
void f(int x, int *p) {
    typeid(T);
    typeid(int*);
    typeid(const T*);
    typeid(int (*)[3]);
    typeid(x);
    typeid((x));
    typeid(p[1]);
    typeid(T).name();
    {int T; typeid(T);}
    typeid(g());
}
