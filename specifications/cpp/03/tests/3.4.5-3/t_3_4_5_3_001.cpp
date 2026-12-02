struct A {
    ~A() { }
};

int main() {
    A a;
    a.~A();
    return 0;
}
