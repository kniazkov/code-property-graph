#include <cassert>

class Vector;
class Matrix { public: int v; };
class Vector { public: int v; };

int main() {
    Vector v;
    v.v = 1;
    assert(v.v == 1);
    return 0;
}
