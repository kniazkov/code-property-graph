class A {
    friend class B;
    int a;
public:
    A() : a(0) {}
};
class B { };
class D : public B {
public:
    int f(A* p) { return p->a; }
};

int main() {
    return 0;
}
