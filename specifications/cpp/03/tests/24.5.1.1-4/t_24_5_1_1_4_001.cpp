#include <iterator>
#include <sstream>

int main() {
    std::istringstream is("1");
    {
        std::istream_iterator<int> it(is);
        (void)it;
    }
    return 0;
}
