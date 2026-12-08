#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("1 2");
    std::istream_iterator<int> it(is);
    std::istream_iterator<int> end;
    assert(*it == 1);
    ++it;
    assert(*it == 2);
    return 0;
}
