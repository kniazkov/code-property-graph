struct B { int f(); };
struct C { int g(); };
struct D : B { using C::g; };

int main() {
    return 0;
}
