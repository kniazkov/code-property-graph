struct A {
    int a;
};

struct C { };

int main() {
    C c;
    c.A::a = 1;
    return 0;
}
