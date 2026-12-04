#include <cassert>
#include <limits>

int main() {
    if (std::numeric_limits<double>::is_iec559) {
        assert(std::numeric_limits<double>::infinity() > 0.0);
    }
    return 0;
}
