struct Base {
    virtual ~Base() {}
};

struct Derived : Base {};

int main() {
    Base* pointer = new Derived;
    delete pointer;
    return 0;
}
