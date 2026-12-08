#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("10 20");
    std::istream_iterator<int> it(is);
    assert(*it == 10);
    ++it;
    assert(*it == 20);
    return 0;
}
