#include <sstream>

int main() {
    std::istringstream is("abcd");
    is.seekg(2, std::ios_base::beg);
    return (is.peek() == 'c') ? 0 : 1;
}
