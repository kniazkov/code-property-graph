#include <sstream>

int main() {
    std::ostringstream os;
    os.put('a');
    return (os.str() == "a") ? 0 : 1;
}
