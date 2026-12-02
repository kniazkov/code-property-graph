struct A {
    ~A();
};

struct B {
    ~B();
};

void f(A* a) {
    a->~B();
}
