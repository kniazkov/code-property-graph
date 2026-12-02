#include <cassert>

namespace NS {
    class T {
        friend int helper(T) { return 1; }
    };
}

int main() {
    NS::T parm;
    assert(helper(parm) == 1);
    return 0;
}
