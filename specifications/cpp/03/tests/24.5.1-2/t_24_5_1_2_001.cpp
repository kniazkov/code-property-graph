#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("7");
    std::istream_iterator<int> it(is);
    assert(*it == 7);
    ++it;
    std::istream_iterator<int> e;
    assert(it == e);
    return 0;
}
