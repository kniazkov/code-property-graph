#include <cassert>
#include <memory>

struct X {
    int v;
};

int main() {
    std::auto_ptr<X> p(new X);
    p->v = 5;
    assert(p->v == 5);
    return 0;
}
