struct A {
    operator int() const { return 1; }
    operator long() const { return 2; }
};

int f(unsigned int x) { return (int)x; }

int main() {
    A a;
    return f(a);
}
