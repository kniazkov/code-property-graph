#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    return (b.pubsync() == 0) ? 0 : 1;
}
