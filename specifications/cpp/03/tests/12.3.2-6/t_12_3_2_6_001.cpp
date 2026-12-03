#include <cassert>

struct B {
    virtual operator int() const { return 1; }
};
struct D : B {
    operator int() const { return 2; }
};

int main() {
    D d;
    B& b = d;
    int i = b;
    assert(i == 2);
    return 0;
}
