#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("1 2");
    std::istream_iterator<int> it(is);
    std::istream_iterator<int> old = it++;
    assert(*old == 1);
    assert(*it == 2);
    return 0;
}
