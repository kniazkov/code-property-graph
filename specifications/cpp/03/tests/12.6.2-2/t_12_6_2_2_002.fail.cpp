struct A { A(); };
struct B : A {
    B() : A(), A() {}
};

int main() {
    return 0;
}
