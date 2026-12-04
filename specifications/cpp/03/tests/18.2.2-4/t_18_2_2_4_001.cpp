#include <cassert>
#include <cfloat>

int main() {
    assert(FLT_MAX > 0.0);
    assert(DBL_MAX >= FLT_MAX);
    return 0;
}
