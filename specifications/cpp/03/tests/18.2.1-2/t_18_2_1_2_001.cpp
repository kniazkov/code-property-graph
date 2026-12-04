#include <cassert>
#include <limits>

int main() {
    assert(std::numeric_limits<bool>::is_specialized);
    assert(std::numeric_limits<char>::is_specialized);
    assert(std::numeric_limits<double>::is_specialized);
    return 0;
}
