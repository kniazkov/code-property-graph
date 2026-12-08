#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("1 2");
    std::istream_iterator<int> it(is);
    std::istream_iterator<int> end;
    int sum = 0;
    while (it != end) {
        sum += *it;
        ++it;
    }
    assert(sum == 3);
    return 0;
}
