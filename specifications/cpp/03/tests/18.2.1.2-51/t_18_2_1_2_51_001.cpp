#include <cassert>
#include <limits>

int main() {
    if (!std::numeric_limits<double>::has_denorm) {
        assert(std::numeric_limits<double>::denorm_min() ==
               std::numeric_limits<double>::min());
    }
    return 0;
}
