#include <cassert>
#include <limits>

int main() {
    std::float_denorm_style s = std::numeric_limits<double>::has_denorm;
    assert(s == std::denorm_absent || s == std::denorm_present ||
           s == std::denorm_indeterminate);
    return 0;
}
