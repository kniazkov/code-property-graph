#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("42");
    std::istream_iterator<int> it(is);
    assert(*it == 42);
    return 0;
}
