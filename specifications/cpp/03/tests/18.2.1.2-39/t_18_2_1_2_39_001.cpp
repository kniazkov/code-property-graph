#include <cassert>
#include <limits>

int main() {
    if (std::numeric_limits<double>::is_iec559) {
        assert(std::numeric_limits<double>::has_signaling_NaN);
    }
    return 0;
}
