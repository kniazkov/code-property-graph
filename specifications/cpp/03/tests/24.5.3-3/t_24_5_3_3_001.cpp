#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("12");
    std::istreambuf_iterator<char> it(is);
    assert(*it == '1');
    ++it;
    assert(*it == '2');
    return 0;
}
