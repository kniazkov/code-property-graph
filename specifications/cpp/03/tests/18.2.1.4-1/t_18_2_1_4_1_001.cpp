#include <cassert>
#include <limits>

int main() {
    assert(std::denorm_indeterminate == -1);
    assert(std::denorm_absent == 0);
    assert(std::denorm_present == 1);
    return 0;
}
