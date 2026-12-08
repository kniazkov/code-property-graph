#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("5");
    std::istream_iterator<int> it(is);
    std::istream_iterator<int> copy(it);
    assert(*copy == 5);
    assert(copy == it);
    return 0;
}
