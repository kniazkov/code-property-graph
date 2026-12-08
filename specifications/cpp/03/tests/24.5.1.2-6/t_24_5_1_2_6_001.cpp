#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("1 2");
    std::istream_iterator<int> a(is);
    std::istream_iterator<int> b(is);
    assert(a == b);
    return 0;
}
