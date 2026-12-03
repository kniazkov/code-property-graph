class A {
    int hidden;
public:
    A() : hidden(0) {}
};

struct D : A {
    int read() { return hidden; }
};

int main() {
    D d;
    return d.read();
}
