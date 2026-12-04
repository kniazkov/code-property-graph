#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<int>::is_bounded);
    return 0;
}
