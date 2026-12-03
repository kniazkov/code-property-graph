#include <cassert>

class E {
public:
    class I { public: int v; };
};

int main() {
    E::I i;
    i.v = 3;
    assert(i.v == 3);
    return 0;
}
