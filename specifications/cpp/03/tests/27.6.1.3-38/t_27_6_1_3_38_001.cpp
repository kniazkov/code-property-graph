#include <sstream>

int main() {
    std::istringstream is("abcd");
    is.seekg(std::streampos(2));
    return (is.peek() == 'c') ? 0 : 1;
}
