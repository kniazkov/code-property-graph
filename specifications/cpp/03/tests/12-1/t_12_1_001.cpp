#include <cassert>

struct A { int v; };
struct B : A {
    B& operator=(const B& s) {
        this->A::operator=(s);
        return *this;
    }
};

int main() {
    B x;
    B y;
    x.v = 5;
    y.v = 0;
    y = x;
    assert(y.v == 5);
    return 0;
}
