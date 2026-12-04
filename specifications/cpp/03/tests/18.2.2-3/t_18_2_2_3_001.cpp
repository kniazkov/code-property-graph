#include <cassert>
#include <cfloat>

int main() {
    assert(FLT_RADIX >= 2);
    assert(DBL_DIG > 0);
    return 0;
}
