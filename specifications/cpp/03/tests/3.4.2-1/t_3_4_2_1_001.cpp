#include <cassert>

namespace NS {
    class T { };
    int f(T) { return 1; }
}

int main() {
    NS::T parm;
    assert(f(parm) == 1);
    return 0;
}
