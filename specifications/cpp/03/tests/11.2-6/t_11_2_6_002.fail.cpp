struct B { };
struct D : B { int m; };

int main() {
    B b;
    B* p = &b;
    p->D::m = 1;
    return 0;
}
