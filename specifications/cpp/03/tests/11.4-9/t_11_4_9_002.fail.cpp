void f() {
    class A {
        friend void missing();
    };
}

int main() {
    return 0;
}
