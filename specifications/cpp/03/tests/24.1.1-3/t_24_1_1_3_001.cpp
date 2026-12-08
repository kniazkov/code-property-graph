#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("5");
    std::istream_iterator<int> it(is);
    std::istream_iterator<int> end;
    assert(*it == 5);
    ++it;
    assert(it == end);
    return 0;
}
