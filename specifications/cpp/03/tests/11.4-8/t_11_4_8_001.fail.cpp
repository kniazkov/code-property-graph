class A {
    friend class B;
    int a;
public:
    A() : a(0) {}
};
class B {
    friend class C;
};
class C {
public:
    int f(A* p) { return p->a; }
};

int main() {
    return 0;
}
