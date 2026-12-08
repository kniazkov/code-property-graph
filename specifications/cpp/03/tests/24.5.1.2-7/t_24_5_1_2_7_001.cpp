#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("1");
    std::istream_iterator<int> a(is);
    std::istream_iterator<int> e;
    assert(a != e);
    return 0;
}
