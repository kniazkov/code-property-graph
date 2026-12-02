#include <cassert>

namespace NS {
    class T { };
    int f(T) { return 2; }
}

int main() {
    NS::T parm;
    assert(f(parm) == 2);
    return 0;
}
