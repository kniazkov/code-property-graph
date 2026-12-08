#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istream_iterator<int> a;
    std::istream_iterator<int> b;
    assert(a == b);
    std::istringstream is("1 2");
    std::istream_iterator<int> c(is);
    assert(!(c == a));
    std::istream_iterator<int> d(is);
    assert(c == d);
    return 0;
}
