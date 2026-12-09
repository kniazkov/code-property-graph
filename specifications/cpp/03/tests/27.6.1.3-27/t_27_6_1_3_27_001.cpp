#include <sstream>

int main() {
    std::istringstream is("");
    return (is.peek() == std::char_traits<char>::eof()) ? 0 : 1;
}
