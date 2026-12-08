#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("9");
    std::istream_iterator<int> it(is);
    const int& v = *it;
    assert(v == 9);
    return 0;
}
